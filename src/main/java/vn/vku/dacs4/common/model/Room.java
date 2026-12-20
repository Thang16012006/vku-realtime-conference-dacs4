package vn.vku.dacs4.common.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Đại diện cho một phòng hội thảo trực tuyến (Conference Room).
 * Sử dụng ConcurrentHashMap để đảm bảo thread-safe khi nhiều client kết nối/ngắt kết nối đồng thời.
 */
public class Room implements Serializable {
    private static final long serialVersionUID = 1L;

    private String roomId;
    private String roomName;
    private transient String roomPin; // Không tuần tự hóa PIN ra JSON/Log vì lý do bảo mật
    private int maxParticipants;
    private String hostId;
    private long createdAt;
    private boolean waitingRoomEnabled;
    private boolean recording;
    
    // Lưu danh sách người tham gia: Key = userId, Value = Participant
    private final Map<String, Participant> participants = new ConcurrentHashMap<>();
    // Lưu danh sách bình chọn đang hoạt động trong phòng: Key = pollId
    private final transient Map<String, PollData> polls = new ConcurrentHashMap<>();

    public Room() {
    }

    public Room(String roomId, String roomName, String roomPin, int maxParticipants, String hostId) {
        this.roomId = roomId;
        this.roomName = roomName;
        this.roomPin = roomPin;
        this.maxParticipants = maxParticipants > 0 ? maxParticipants : 20;
        this.hostId = hostId;
        this.createdAt = System.currentTimeMillis();
    }

    public String getRoomId() {
        return roomId;
    }

    public void setRoomId(String roomId) {
        this.roomId = roomId;
    }

    public String getRoomName() {
        return roomName;
    }

    public void setRoomName(String roomName) {
        this.roomName = roomName;
    }

    public String getRoomPin() {
        return roomPin;
    }

    public void setRoomPin(String roomPin) {
        this.roomPin = roomPin;
    }

    public int getMaxParticipants() {
        return maxParticipants;
    }

    public void setMaxParticipants(int maxParticipants) {
        this.maxParticipants = maxParticipants;
    }

    public String getHostId() {
        return hostId;
    }

    public void setHostId(String hostId) {
        this.hostId = hostId;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public Map<String, Participant> getParticipants() {
        return participants;
    }

    public List<Participant> getParticipantList() {
        return new ArrayList<>(participants.values());
    }

    public boolean addParticipant(Participant participant) {
        if (participants.size() >= maxParticipants) {
            return false;
        }
        participants.put(participant.getUserId(), participant);
        return true;
    }

    public Participant removeParticipant(String userId) {
        return participants.remove(userId);
    }

    public Participant getParticipant(String userId) {
        return participants.get(userId);
    }

    public int getParticipantCount() {
        return participants.size();
    }

    public boolean isFull() {
        return participants.size() >= maxParticipants;
    }

    public boolean checkPin(String inputPin) {
        if (roomPin == null || roomPin.isEmpty()) {
            return true;
        }
        return roomPin.equals(inputPin);
    }

    public boolean isWaitingRoomEnabled() {
        return waitingRoomEnabled;
    }

    public void setWaitingRoomEnabled(boolean waitingRoomEnabled) {
        this.waitingRoomEnabled = waitingRoomEnabled;
    }

    public boolean isRecording() {
        return recording;
    }

    public void setRecording(boolean recording) {
        this.recording = recording;
    }

    public Map<String, PollData> getPolls() {
        return polls;
    }

    public void addPoll(PollData poll) {
        if (poll != null && poll.getPollId() != null) {
            polls.put(poll.getPollId(), poll);
        }
    }

    public PollData getPoll(String pollId) {
        return pollId != null ? polls.get(pollId) : null;
    }
}
