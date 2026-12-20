package vn.vku.dacs4.common.model;

import java.io.Serializable;
import java.util.*;

/**
 * Mô hình dữ liệu cho Bình chọn trực tiếp (Live Poll) trong phòng hội thảo.
 */
public class PollData implements Serializable {
    private static final long serialVersionUID = 1L;

    private String pollId;
    private String roomId;
    private String question;
    private String creatorName;
    private List<String> options = new ArrayList<>();
    // Key = userId, Value = optionIndex (0..options.size()-1)
    private Map<String, Integer> votes = new LinkedHashMap<>();
    private boolean closed;
    private long createdAt;

    public PollData() {}

    public PollData(String pollId, String roomId, String question, String creatorName, List<String> options) {
        this.pollId = pollId;
        this.roomId = roomId;
        this.question = question;
        this.creatorName = creatorName;
        this.options = options != null ? new ArrayList<>(options) : new ArrayList<>();
        this.closed = false;
        this.createdAt = System.currentTimeMillis();
    }

    public synchronized void castVote(String userId, int optionIndex) {
        if (closed) return;
        if (optionIndex >= 0 && optionIndex < options.size()) {
            votes.put(userId, optionIndex);
        }
    }

    public synchronized int[] getVoteCounts() {
        int[] counts = new int[options.size()];
        for (Integer idx : votes.values()) {
            if (idx != null && idx >= 0 && idx < counts.length) {
                counts[idx]++;
            }
        }
        return counts;
    }

    public synchronized int getTotalVotes() {
        return votes.size();
    }

    public String getPollId() { return pollId; }
    public void setPollId(String pollId) { this.pollId = pollId; }

    public String getRoomId() { return roomId; }
    public void setRoomId(String roomId) { this.roomId = roomId; }

    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }

    public String getCreatorName() { return creatorName; }
    public void setCreatorName(String creatorName) { this.creatorName = creatorName; }

    public List<String> getOptions() { return options; }
    public void setOptions(List<String> options) { this.options = options; }

    public Map<String, Integer> getVotes() { return votes; }
    public void setVotes(Map<String, Integer> votes) { this.votes = votes; }

    public boolean isClosed() { return closed; }
    public void setClosed(boolean closed) { this.closed = closed; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
}
