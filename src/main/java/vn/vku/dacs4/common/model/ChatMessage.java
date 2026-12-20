package vn.vku.dacs4.common.model;

import java.io.Serializable;
import java.util.UUID;

/**
 * Đại diện cho một tin nhắn văn bản trong kênh trò chuyện của phòng họp.
 * Hỗ trợ lưu trữ bản gốc và bản dịch tự động khi giao tiếp đa ngôn ngữ.
 */
public class ChatMessage implements Serializable {
    private static final long serialVersionUID = 1L;

    private String messageId;
    private String roomId;
    private String senderId;
    private String senderName;
    private String content;
    private String translatedContent; // Bản dịch tự động (nếu có)
    private String sourceLanguage;    // Ngôn ngữ nguồn (ví dụ: "en", "vi", "ja")
    private long timestamp;
    private boolean isSystemMessage;  // Tin nhắn từ hệ thống (VD: "Nguyễn Văn A đã vào phòng")

    public ChatMessage() {
    }

    public ChatMessage(String roomId, String senderId, String senderName, String content) {
        this.messageId = UUID.randomUUID().toString();
        this.roomId = roomId;
        this.senderId = senderId;
        this.senderName = senderName;
        this.content = content;
        this.timestamp = System.currentTimeMillis();
        this.isSystemMessage = false;
    }

    public static ChatMessage createSystemMessage(String roomId, String content) {
        ChatMessage msg = new ChatMessage(roomId, "SYSTEM", "Hệ thống", content);
        msg.setSystemMessage(true);
        return msg;
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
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

    public String getSenderName() {
        return senderName;
    }

    public void setSenderName(String senderName) {
        this.senderName = senderName;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getTranslatedContent() {
        return translatedContent;
    }

    public void setTranslatedContent(String translatedContent) {
        this.translatedContent = translatedContent;
    }

    public String getSourceLanguage() {
        return sourceLanguage;
    }

    public void setSourceLanguage(String sourceLanguage) {
        this.sourceLanguage = sourceLanguage;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public boolean isSystemMessage() {
        return isSystemMessage;
    }

    public void setSystemMessage(boolean systemMessage) {
        isSystemMessage = systemMessage;
    }
}
