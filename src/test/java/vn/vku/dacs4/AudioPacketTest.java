package vn.vku.dacs4;

import org.junit.jupiter.api.Test;
import vn.vku.dacs4.common.model.AudioPacket;

import static org.junit.jupiter.api.Assertions.*;

public class AudioPacketTest {

    @Test
    public void testSerializationAndDeserialization() {
        String roomId = "VKU123";
        String senderId = "user001";
        long seq = 42;
        long timestamp = System.currentTimeMillis();
        byte[] payload = new byte[]{1, 2, 3, 4, 5, 10, 20, 30};

        AudioPacket packet = new AudioPacket(roomId, senderId, seq, timestamp, payload);
        byte[] bytes = packet.toBytes();

        assertNotNull(bytes);
        assertTrue(bytes.length > payload.length);

        AudioPacket decoded = AudioPacket.fromBytes(bytes, bytes.length);
        assertNotNull(decoded);
        assertEquals(roomId, decoded.getRoomId());
        assertEquals(senderId, decoded.getSenderId());
        assertEquals(seq, decoded.getSequenceNumber());
        assertEquals(timestamp, decoded.getTimestamp());
        assertArrayEquals(payload, decoded.getAudioData());
    }

    @Test
    public void testCorruptedPacketReturnsNull() {
        byte[] corrupted = new byte[]{0x00, 0x01, 0x02};
        AudioPacket decoded = AudioPacket.fromBytes(corrupted, corrupted.length);
        assertNull(decoded, "Gói tin hỏng hoặc sai magic byte phải trả về null để bảo đảm server không crash");
    }
}
