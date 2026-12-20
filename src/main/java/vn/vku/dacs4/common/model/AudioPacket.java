package vn.vku.dacs4.common.model;

import vn.vku.dacs4.common.Constants;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Đại diện cho gói tin âm thanh truyền tải qua Socket UDP.
 * Sử dụng định dạng nhị phân tối ưu hóa để đảm bảo độ trễ thấp nhất:
 * [Magic (1B)] [RoomIdLen (1B)] [RoomId (var)] [SenderIdLen (1B)] [SenderId (var)] 
 * [SeqNum (8B)] [Timestamp (8B)] [PayloadLen (2B)] [Audio Data (var)]
 */
public class AudioPacket implements Comparable<AudioPacket> {
    private String roomId;
    private String senderId;
    private long sequenceNumber;
    private long timestamp;
    private byte[] audioData;

    public AudioPacket(String roomId, String senderId, long sequenceNumber, long timestamp, byte[] audioData) {
        this.roomId = roomId != null ? roomId : "";
        this.senderId = senderId != null ? senderId : "";
        this.sequenceNumber = sequenceNumber;
        this.timestamp = timestamp;
        this.audioData = audioData != null ? audioData : new byte[0];
    }

    /**
     * Đóng gói đối tượng AudioPacket thành mảng byte nhị phân để gửi qua DatagramPacket.
     */
    public byte[] toBytes() {
        byte[] roomBytes = roomId.getBytes(StandardCharsets.UTF_8);
        byte[] senderBytes = senderId.getBytes(StandardCharsets.UTF_8);
        int totalLength = 1 + 1 + roomBytes.length + 1 + senderBytes.length + 8 + 8 + 2 + audioData.length;

        ByteBuffer buffer = ByteBuffer.allocate(totalLength);
        buffer.put(Constants.AUDIO_PACKET_MAGIC);
        
        buffer.put((byte) roomBytes.length);
        buffer.put(roomBytes);
        
        buffer.put((byte) senderBytes.length);
        buffer.put(senderBytes);
        
        buffer.putLong(sequenceNumber);
        buffer.putLong(timestamp);
        
        buffer.putShort((short) audioData.length);
        buffer.put(audioData);

        return buffer.array();
    }

    /**
     * Giải mã mảng byte nhận được từ DatagramPacket thành đối tượng AudioPacket.
     * Trả về null nếu gói tin bị hỏng hoặc sai magic byte.
     */
    public static AudioPacket fromBytes(byte[] data, int length) {
        if (data == null || length < 21) { // 1 + 1 + 0 + 1 + 0 + 8 + 8 + 2 = 21 bytes tối thiểu
            return null;
        }

        try {
            ByteBuffer buffer = ByteBuffer.wrap(data, 0, length);
            byte magic = buffer.get();
            if (magic != Constants.AUDIO_PACKET_MAGIC) {
                return null; // Không phải gói tin của hệ thống VKU Conference
            }

            int roomLen = buffer.get() & 0xFF;
            if (buffer.remaining() < roomLen) return null;
            byte[] roomBytes = new byte[roomLen];
            buffer.get(roomBytes);
            String roomId = new String(roomBytes, StandardCharsets.UTF_8);

            int senderLen = buffer.get() & 0xFF;
            if (buffer.remaining() < senderLen) return null;
            byte[] senderBytes = new byte[senderLen];
            buffer.get(senderBytes);
            String senderId = new String(senderBytes, StandardCharsets.UTF_8);

            if (buffer.remaining() < 18) return null; // 8 + 8 + 2
            long seq = buffer.getLong();
            long time = buffer.getLong();
            int payloadLen = buffer.getShort() & 0xFFFF;

            if (buffer.remaining() < payloadLen) return null;
            byte[] audio = new byte[payloadLen];
            buffer.get(audio);

            return new AudioPacket(roomId, senderId, seq, time, audio);
        } catch (Exception e) {
            return null; // Bắt ngoại lệ parsing và trả về null, không gây crash luồng nhận
        }
    }

    public String getRoomId() {
        return roomId;
    }

    public String getSenderId() {
        return senderId;
    }

    public long getSequenceNumber() {
        return sequenceNumber;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public byte[] getAudioData() {
        return audioData;
    }

    @Override
    public int compareTo(AudioPacket other) {
        // Dùng cho Jitter Buffer (sắp xếp theo sequence number tăng dần)
        return Long.compare(this.sequenceNumber, other.sequenceNumber);
    }
}
