package vn.vku.dacs4.server.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import vn.vku.dacs4.common.model.MeetingRecord;
import vn.vku.dacs4.common.model.Participant;
import vn.vku.dacs4.common.model.PollData;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Kho lưu trữ bền vững Lịch sử cuộc họp (Meeting History Persistence).
 * Tự động ghi đồng bộ ra tệp data/meeting_history.json (Atomic Write) để không mất dữ liệu khi tắt/mở lại Server.
 */
public class MeetingHistoryStore {
    private static final Logger LOGGER = Logger.getLogger(MeetingHistoryStore.class.getName());
    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path storagePath;
    private final Object fileLock = new Object();

    // Toàn bộ lịch sử cuộc họp (Key = meetingId)
    private final Map<String, MeetingRecord> allMeetings = new ConcurrentHashMap<>();
    // Ánh xạ phòng đang mở -> meetingId hiện tại
    private final Map<String, String> activeRoomToMeetingId = new ConcurrentHashMap<>();

    public MeetingHistoryStore() {
        this(Paths.get("data", "meeting_history.json"));
    }

    public MeetingHistoryStore(Path storagePath) {
        this.storagePath = storagePath.toAbsolutePath().normalize();
        loadFromDisk();
    }

    private void loadFromDisk() {
        synchronized (fileLock) {
            try {
                Files.createDirectories(storagePath.getParent());
                if (!Files.exists(storagePath)) return;

                String json = Files.readString(storagePath, StandardCharsets.UTF_8);
                if (json == null || json.isBlank()) return;

                Type listType = new TypeToken<List<MeetingRecord>>() {}.getType();
                List<MeetingRecord> loaded = PRETTY_GSON.fromJson(json, listType);
                if (loaded != null) {
                    for (MeetingRecord rec : loaded) {
                        if (rec != null && rec.meetingId != null) {
                            // Nếu server trước đó tắt đột ngột, đánh dấu các phiên cũ là đã kết thúc
                            if (rec.active) {
                                rec.active = false;
                                if (rec.endTime <= 0) rec.endTime = System.currentTimeMillis();
                            }
                            allMeetings.put(rec.meetingId, rec);
                        }
                    }
                    LOGGER.info("Đã nạp " + allMeetings.size() + " bản ghi lịch sử cuộc họp từ " + storagePath);
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Không thể nạp lịch sử cuộc họp từ đĩa", e);
            }
        }
    }

    public void persistToDisk() {
        synchronized (fileLock) {
            try {
                Files.createDirectories(storagePath.getParent());
                List<MeetingRecord> list = getAllMeetingsSorted();
                String json = PRETTY_GSON.toJson(list);

                Path tmpPath = storagePath.resolveSibling(storagePath.getFileName() + ".tmp");
                Files.writeString(tmpPath, json, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
                try {
                    Files.move(tmpPath, storagePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmpPath, storagePath, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "Lỗi lưu lịch sử cuộc họp xuống đĩa", e);
            }
        }
    }

    public MeetingRecord startMeeting(String roomId, String roomName, String hostName) {
        String meetingId = roomId + "_" + System.currentTimeMillis();
        MeetingRecord rec = new MeetingRecord(meetingId, roomId, roomName, hostName);
        allMeetings.put(meetingId, rec);
        activeRoomToMeetingId.put(roomId, meetingId);
        persistToDisk();
        return rec;
    }

    public MeetingRecord getActiveMeetingByRoom(String roomId) {
        if (roomId == null) return null;
        String meetingId = activeRoomToMeetingId.get(roomId);
        return meetingId != null ? allMeetings.get(meetingId) : null;
    }

    public MeetingRecord getOrCreateActiveMeeting(String roomId, String roomName) {
        MeetingRecord rec = getActiveMeetingByRoom(roomId);
        if (rec == null) {
            rec = startMeeting(roomId, roomName != null ? roomName : roomId, "Host");
        }
        return rec;
    }

    public void recordParticipantJoin(String roomId, String roomName, Participant p) {
        MeetingRecord rec = getOrCreateActiveMeeting(roomId, roomName);
        synchronized (rec) {
            if (p.isHost() && (rec.hostName == null || "Host".equals(rec.hostName))) {
                rec.hostName = p.getDisplayName();
            }
            MeetingRecord.ParticipantLog log = new MeetingRecord.ParticipantLog();
            log.userId = p.getUserId();
            log.displayName = p.getDisplayName();
            log.countryCode = p.getCountryCode();
            log.isHost = p.isHost();
            log.joinedAt = System.currentTimeMillis();
            log.leftAt = 0;
            rec.participants.add(log);
        }
        persistToDisk();
    }

    public void recordParticipantLeave(String roomId, String userId) {
        MeetingRecord rec = getActiveMeetingByRoom(roomId);
        if (rec == null) return;
        synchronized (rec) {
            for (int i = rec.participants.size() - 1; i >= 0; i--) {
                MeetingRecord.ParticipantLog log = rec.participants.get(i);
                if (userId.equals(log.userId) && log.leftAt == 0) {
                    log.leftAt = System.currentTimeMillis();
                    break;
                }
            }
        }
        persistToDisk();
    }

    public void recordChatMessage(String roomId, String senderName, String content, long timestamp) {
        MeetingRecord rec = getActiveMeetingByRoom(roomId);
        if (rec == null) return;
        synchronized (rec) {
            MeetingRecord.ChatLog log = new MeetingRecord.ChatLog();
            log.senderName = senderName;
            log.content = content;
            log.timestamp = timestamp;
            rec.chatMessages.add(log);
        }
        persistToDisk();
    }

    public void recordSharedFile(String roomId, String fileId, String fileName, long fileSize, String sha256, String uploader) {
        MeetingRecord rec = getActiveMeetingByRoom(roomId);
        if (rec == null) return;
        synchronized (rec) {
            MeetingRecord.FileLog log = new MeetingRecord.FileLog();
            log.fileId = fileId;
            log.fileName = fileName;
            log.fileSize = fileSize;
            log.sha256 = sha256 != null ? sha256 : "";
            log.uploader = uploader;
            log.uploadedAt = System.currentTimeMillis();
            rec.sharedFiles.add(log);
        }
        persistToDisk();
    }

    public void recordOrUpdatePoll(String roomId, PollData poll) {
        MeetingRecord rec = getActiveMeetingByRoom(roomId);
        if (rec == null || poll == null) return;
        synchronized (rec) {
            boolean updated = false;
            for (int i = 0; i < rec.polls.size(); i++) {
                if (poll.getPollId().equals(rec.polls.get(i).getPollId())) {
                    rec.polls.set(i, poll);
                    updated = true;
                    break;
                }
            }
            if (!updated) {
                rec.polls.add(poll);
            }
        }
        persistToDisk();
    }

    public void recordAudioRecording(String roomId, String fileName, long fileSize, long durationSeconds) {
        MeetingRecord rec = getActiveMeetingByRoom(roomId);
        if (rec == null) return;
        synchronized (rec) {
            MeetingRecord.RecordingLog log = new MeetingRecord.RecordingLog();
            log.fileName = fileName;
            log.fileSize = fileSize;
            log.durationSeconds = durationSeconds;
            log.createdAt = System.currentTimeMillis();
            rec.recordings.add(log);
        }
        persistToDisk();
    }

    public void endMeeting(String roomId) {
        String meetingId = activeRoomToMeetingId.remove(roomId);
        if (meetingId == null) return;
        MeetingRecord rec = allMeetings.get(meetingId);
        if (rec != null) {
            synchronized (rec) {
                rec.active = false;
                rec.endTime = System.currentTimeMillis();
                for (MeetingRecord.ParticipantLog p : rec.participants) {
                    if (p.leftAt == 0) p.leftAt = rec.endTime;
                }
            }
            persistToDisk();
        }
    }

    public void endAllActiveMeetings() {
        for (String roomId : new ArrayList<>(activeRoomToMeetingId.keySet())) {
            endMeeting(roomId);
        }
        persistToDisk();
    }

    public MeetingRecord getMeetingById(String meetingId) {
        return meetingId != null ? allMeetings.get(meetingId) : null;
    }

    public List<MeetingRecord> getAllMeetingsSorted() {
        List<MeetingRecord> list = new ArrayList<>(allMeetings.values());
        list.sort((a, b) -> Long.compare(b.startTime, a.startTime));
        return list;
    }
}
