package vn.vku.dacs4;

import org.junit.jupiter.api.Test;
import vn.vku.dacs4.common.model.Participant;
import vn.vku.dacs4.common.model.Room;
import vn.vku.dacs4.server.core.RoomManager;

import static org.junit.jupiter.api.Assertions.*;

public class RoomManagerTest {

    @Test
    public void testCreateRoomAndTokens() {
        RoomManager manager = new RoomManager();
        Room room = manager.createRoom("Phòng Thử Nghiệm", "1234", 10, "HOST1");

        assertNotNull(room);
        assertNotNull(room.getRoomId());
        assertTrue(room.checkPin("1234"));
        assertFalse(room.checkPin("9999"));

        // Sinh token
        String token = manager.generateJoinToken(room.getRoomId(), "Thắng", false);
        assertNotNull(token);

        // Tiêu thụ token (token chỉ dùng được 1 lần)
        RoomManager.TokenInfo info = manager.validateAndConsumeToken(token, room.getRoomId());
        assertNotNull(info);
        assertEquals("Thắng", info.getDisplayName());
        assertFalse(info.isHost());

        // Tiêu thụ lại lần thứ 2 phải thất bại
        RoomManager.TokenInfo info2 = manager.validateAndConsumeToken(token, room.getRoomId());
        assertNull(info2, "Token sau khi tiêu thụ phải bị vô hiệu hóa ngay");
    }

    @Test
    public void testParticipantLimit() {
        RoomManager manager = new RoomManager();
        Room room = manager.createRoom("Phòng Nhỏ", "", 2, "HOST");

        Participant p1 = new Participant("U1", "User 1", "127.0.0.1", 5001, 6001, true, "VN");
        Participant p2 = new Participant("U2", "User 2", "127.0.0.1", 5002, 6002, false, "VN");
        Participant p3 = new Participant("U3", "User 3", "127.0.0.1", 5003, 6003, false, "US");

        assertTrue(room.addParticipant(p1));
        assertTrue(room.addParticipant(p2));
        assertFalse(room.addParticipant(p3), "Không được phép vượt quá giới hạn người tham gia (maxParticipants)");
        assertTrue(room.isFull());
    }
}
