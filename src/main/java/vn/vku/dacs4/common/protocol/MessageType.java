package vn.vku.dacs4.common.protocol;

/**
 * Danh sách toàn diện các loại bản tin điều khiển và báo hiệu trao đổi qua Socket TCP.
 */
public enum MessageType {
    // --- GIAI ĐOẠN BẮT TAY & THAM GIA PHÒNG ---
    JOIN_REQUEST,       // Client yêu cầu vào phòng (gửi token, roomId, tên, udpPort, country)
    JOIN_SUCCESS,       // Server chấp nhận (trả về userId, danh sách thành viên hiện có)
    JOIN_REJECTED,      // Server từ chối (sai PIN, đầy phòng, token hết hạn)

    // --- QUẢN LÝ THÀNH VIÊN & HIỆN DIỆN ---
    USER_JOINED,        // Server broadcast có người mới vào phòng
    USER_LEFT,          // Server broadcast có người rời phòng hoặc ngắt kết nối
    STATE_CHANGE,       // Client thông báo thay đổi trạng thái (Bật/Tắt Mic, Cam)

    // --- TƯƠNG TÁC THỜI GIAN THỰC & CHIA SẺ ---
    CHAT_MESSAGE,       // Tin nhắn văn bản trong phòng (kèm bản dịch song ngữ nếu có)
    FILE_SHARED,        // Thông báo chia sẻ tệp tin tài liệu trong phòng (kèm link tải)
    SCREEN_FRAME,       // Khung hình chia sẻ màn hình trình chiếu thời gian thực
    VIDEO_FRAME,        // Khung hình video Webcam thời gian thực của từng thành viên
    HOST_COMMAND,       // Lệnh từ chủ tọa: MUTE_ALL hoặc KICK
    KICKED,             // Thông báo bị chủ tọa mời ra khỏi phòng

    // --- PHÒNG CHỜ DUYỆT (WAITING ROOM) ---
    WAITING_ROOM_STATUS, // Thông báo cho người mới vào rằng đang đợi Chủ tọa duyệt
    WAITING_ROOM_UPDATE, // Gửi danh sách người đang chờ duyệt cho Chủ tọa

    // --- BÌNH CHỌN TRỰC TIẾP (LIVE POLL) ---
    POLL_CREATE,         // Chủ tọa tạo cuộc bình chọn mới
    POLL_VOTE,           // Thành viên gửi phiếu bầu chọn
    POLL_CLOSE,          // Chủ tọa đóng bình chọn
    POLL_UPDATE,         // Server broadcast trạng thái & tỷ lệ % bình chọn realtime

    // --- GHI ÂM CUỘC HỌP (SERVER AUDIO RECORDING) ---
    RECORDING_STATE,     // Server broadcast trạng thái đang ghi âm (.wav)

    // --- ĐO ĐẠC MẠNG & KEEPALIVE ---
    PING,               // Đo độ trễ mạng RTT (Ping request kèm timestamp)
    PONG,               // Phản hồi PONG kèm timestamp gốc để tính RTT
    ERROR               // Thông báo lỗi chung
}
