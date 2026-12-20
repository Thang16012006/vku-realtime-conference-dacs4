package vn.vku.dacs4;

import org.junit.jupiter.api.Test;
import vn.vku.dacs4.client.audio.JitterBuffer;
import vn.vku.dacs4.common.model.AudioPacket;

import static org.junit.jupiter.api.Assertions.*;

public class JitterBufferTest {

    @Test
    public void testReorderingOutOfOrderPackets() {
        // Target 2 packets threshold, max 10
        JitterBuffer buffer = new JitterBuffer(2, 10);

        AudioPacket p2 = new AudioPacket("R1", "U1", 2, System.currentTimeMillis(), new byte[]{2});
        AudioPacket p1 = new AudioPacket("R1", "U1", 1, System.currentTimeMillis(), new byte[]{1});

        // Đẩy gói 2 trước gói 1 (gói tin đến lộn xộn qua mạng UDP)
        buffer.push(p2);
        buffer.push(p1);

        // Khi poll, gói có seq nhỏ hơn (p1) phải được lấy ra trước
        byte[] first = buffer.poll();
        assertNotNull(first);
        assertEquals(1, first[0]);

        byte[] second = buffer.poll();
        assertNotNull(second);
        assertEquals(2, second[0]);
    }

    @Test
    public void testDropLatePackets() {
        JitterBuffer buffer = new JitterBuffer(1, 10);

        AudioPacket p5 = new AudioPacket("R1", "U1", 5, System.currentTimeMillis(), new byte[]{5});
        buffer.push(p5);
        buffer.poll(); // đã phát tới seq 5

        // Gói 3 đến quá muộn sau khi gói 5 đã phát
        AudioPacket p3 = new AudioPacket("R1", "U1", 3, System.currentTimeMillis(), new byte[]{3});
        buffer.push(p3);

        assertNull(buffer.poll(), "Gói đến muộn phải bị loại bỏ để tránh giật lùi âm thanh");
    }
}
