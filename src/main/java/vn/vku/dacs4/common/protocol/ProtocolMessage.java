package vn.vku.dacs4.common.protocol;

import java.io.Serializable;

/**
 * Cấu trúc bản tin chuẩn trao đổi qua kênh Socket TCP.
 * Định dạng: Chuỗi JSON trên một dòng duy nhất (Newline-Delimited JSON), kết thúc bằng ký tự '\n'.
 * Giúp việc đọc và phân tích gói tin qua BufferedReader trở nên tin cậy, không bị dính gói hay phân mảnh.
 */
public class ProtocolMessage implements Serializable {
    private static final long serialVersionUID = 1L;

    private MessageType type;
    private String roomId;
    private String senderId;
    private String payload; // Chuỗi JSON chứa dữ liệu chi tiết của từng loại bản tin
    private long timestamp;

    public ProtocolMessage() {
        this.timestamp = System.currentTimeMillis();
    }

    public ProtocolMessage(MessageType type, String roomId, String senderId, String payload) {
        this.type = type;
        this.roomId = roomId;
        this.senderId = senderId;
        this.payload = payload;
        this.timestamp = System.currentTimeMillis();
    }

    public static ProtocolMessage create(MessageType type, String roomId, String senderId, Object payloadObj) {
        String payloadJson = (payloadObj instanceof String) ? (String) payloadObj : JsonUtils.toJson(payloadObj);
        return new ProtocolMessage(type, roomId, senderId, payloadJson);
    }

    public MessageType getType() {
        return type;
    }

    public void setType(MessageType type) {
        this.type = type;
    }

    public String getRoomId() {
        return roomId;
    }

    public void setRoomId(String roomId) {
        this.roomId = roomId;
    }

    public String getSenderId() {
        return senderId;
    }

    public void setSenderId(String senderId) {
        this.senderId = senderId;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public <T> T getPayloadAs(Class<T> clazz) {
        if (payload == null || payload.isBlank()) return null;
        return JsonUtils.fromJson(payload, clazz);
    }

    /**
     * Chuyển thành chuỗi JSON một dòng chuẩn bị truyền qua TCP Socket.
     */
    public String serialize() {
        return JsonUtils.toJson(this);
    }

    /**
     * Khôi phục bản tin từ dòng văn bản JSON nhận được.
     */
    public static ProtocolMessage deserialize(String line) {
        if (line == null || line.isBlank()) return null;
        return JsonUtils.fromJson(line.trim(), ProtocolMessage.class);
    }
}
