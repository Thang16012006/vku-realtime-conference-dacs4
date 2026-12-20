package vn.vku.dacs4.common.model;

import java.io.Serializable;
import java.util.*;

/**
 * Bản ghi lưu trữ bền vững toàn bộ lịch sử một phiên hội thảo (Meeting History Archive).
 * Bao gồm: Thông tin phòng, danh sách thành viên, lịch sử chat, tệp tin chia sẻ (SHA-256), kết quả bình chọn và bản ghi âm .wav.
 */
public class MeetingRecord implements Serializable {
    private static final long serialVersionUID = 1L;

    public static class ParticipantLog implements Serializable {
        public String userId;
        public String displayName;
        public String countryCode;
        public boolean isHost;
        public long joinedAt;
        public long leftAt;
    }

    public static class ChatLog implements Serializable {
        public String senderName;
        public String content;
        public long timestamp;
    }

    public static class FileLog implements Serializable {
        public String fileId;
        public String fileName;
        public long fileSize;
        public String sha256;
        public String uploader;
        public long uploadedAt;
    }

    public static class RecordingLog implements Serializable {
        public String fileName;
        public long fileSize;
        public long durationSeconds;
        public long createdAt;
    }

    public String meetingId;
    public String roomId;
    public String roomName;
    public String hostName;
    public long startTime;
    public long endTime;
    public boolean active;

    public List<ParticipantLog> participants = new ArrayList<>();
    public List<ChatLog> chatMessages = new ArrayList<>();
    public List<FileLog> sharedFiles = new ArrayList<>();
    public List<PollData> polls = new ArrayList<>();
    public List<RecordingLog> recordings = new ArrayList<>();

    public MeetingRecord() {}

    public MeetingRecord(String meetingId, String roomId, String roomName, String hostName) {
        this.meetingId = meetingId;
        this.roomId = roomId;
        this.roomName = roomName;
        this.hostName = hostName != null ? hostName : "Host";
        this.startTime = System.currentTimeMillis();
        this.endTime = 0;
        this.active = true;
    }

    public long getDurationSeconds() {
        long refEnd = (endTime > 0) ? endTime : System.currentTimeMillis();
        return Math.max(0, (refEnd - startTime) / 1000);
    }
}
