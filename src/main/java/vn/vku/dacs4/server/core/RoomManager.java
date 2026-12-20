package vn.vku.dacs4.server.core;

import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.model.Participant;
import vn.vku.dacs4.common.model.Room;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Quản lý toàn bộ danh sách phòng hội thảo và mã Token tham gia phòng.
 * Đảm bảo Thread-safe tuyệt đối khi nhiều luồng truy cập đồng thời thông qua ConcurrentHashMap.
 */
public class RoomManager {
    private static final Logger LOGGER = Logger.getLogger(RoomManager.class.getName());

    // Quản lý phòng: Key = Room ID
    private final Map<String, Room> rooms = new ConcurrentHashMap<>();

    // Quản lý Token xác thực: Key = Token String, Value = TokenInfo
    private final Map<String, TokenInfo> validTokens = new ConcurrentHashMap<>();

    public static class TokenInfo {
        private final String roomId;
        private final String displayName;
        private final boolean isHost;
        private final long expiryTime;

        public TokenInfo(String roomId, String displayName, boolean isHost, long expiryTime) {
            this.roomId = roomId;
            this.displayName = displayName;
            this.isHost = isHost;
            this.expiryTime = expiryTime;
        }

        public String getRoomId() {
            return roomId;
        }

        public String getDisplayName() {
            return displayName;
        }

        public boolean isHost() {
            return isHost;
        }

        public boolean isExpired() {
            return System.currentTimeMillis() > expiryTime;
        }
    }

    /**
     * Tạo một phòng hội thảo mới và đăng ký vào hệ thống.
     */
    public Room createRoom(String roomName, String pin, int maxParticipants, String hostId) {
        String roomId = generateShortRoomId();
        Room room = new Room(roomId, roomName, pin, maxParticipants, hostId);
        rooms.put(roomId, room);
        LOGGER.info("Đã tạo phòng hội thảo mới: " + roomName + " (ID: " + roomId + ")");
        return room;
    }

    public Room getRoom(String roomId) {
        if (roomId == null) return null;
        return rooms.get(roomId);
    }

    public List<Room> getAllRooms() {
        return new ArrayList<>(rooms.values());
    }

    public boolean removeRoom(String roomId) {
        Room removed = rooms.remove(roomId);
        if (removed != null) {
            LOGGER.info("Đã đóng phòng hội thảo: " + removed.getRoomName() + " (ID: " + roomId + ")");
            return true;
        }
        return false;
    }

    /**
     * Cấp phát Token tham gia có hạn dùng (5 phút) cho người dùng sau khi xác thực PIN thành công.
     */
    public String generateJoinToken(String roomId, String displayName, boolean isHost) {
        cleanExpiredTokens();
        String token = UUID.randomUUID().toString().replace("-", "");
        long expiry = System.currentTimeMillis() + (Constants.TOKEN_VALIDITY_SECONDS * 1000L);
        validTokens.put(token, new TokenInfo(roomId, displayName, isHost, expiry));
        return token;
    }

    /**
     * Xác thực và tiêu thụ Token (chỉ dùng 1 lần để thiết lập kết nối TCP).
     */
    public TokenInfo validateAndConsumeToken(String token, String expectedRoomId) {
        if (token == null) return null;
        TokenInfo info = validTokens.remove(token);
        if (info == null) return null;
        if (info.isExpired()) return null;
        if (!info.getRoomId().equalsIgnoreCase(expectedRoomId)) return null;
        return info;
    }

    /**
     * Dọn dẹp các token đã quá hạn để tránh rò rỉ bộ nhớ.
     */
    public void cleanExpiredTokens() {
        long now = System.currentTimeMillis();
        validTokens.entrySet().removeIf(entry -> entry.getValue().isExpired());
    }

    /**
     * Tìm phòng chứa một participant cụ thể theo userId.
     */
    public Room findRoomByUserId(String userId) {
        for (Room room : rooms.values()) {
            if (room.getParticipant(userId) != null) {
                return room;
            }
        }
        return null;
    }

    public int getTotalClientsCount() {
        int count = 0;
        for (Room r : rooms.values()) {
            count += r.getParticipantCount();
        }
        return count;
    }

    private String generateShortRoomId() {
        // Sinh mã phòng ngẫu nhiên 6 ký tự viết hoa dễ đọc (ví dụ: VKU-982)
        int num = 100 + new Random().nextInt(900);
        return "VKU" + num;
    }
}
