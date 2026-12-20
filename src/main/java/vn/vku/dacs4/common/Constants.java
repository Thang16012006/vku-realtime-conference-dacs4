package vn.vku.dacs4.common;

/**
 * Định nghĩa tập trung toàn bộ hằng số của hệ thống hội thảo trực tuyến VKU.
 * Tránh magic numbers và hardcoded strings trong toàn bộ dự án.
 */
public final class Constants {

    private Constants() {
        // Ngăn chặn khởi tạo lớp tiện ích
    }

    // --- CẤU HÌNH MẠNG MẶC ĐỊNH ---
    public static final String DEFAULT_HOST = "0.0.0.0";
    public static final int DEFAULT_HTTP_PORT = 8080;
    public static final int DEFAULT_TCP_PORT = 8888;
    public static final int DEFAULT_UDP_PORT = 9999;
    public static final int DEFAULT_DISCOVERY_PORT = 9998;
    public static final String DISCOVERY_REQUEST_MAGIC = "VKU_DISCOVER_SERVER_V1";
    public static final String DISCOVERY_RESPONSE_PREFIX = "VKU_SERVER_INFO|";
    public static final int SO_TIMEOUT_MS = 15000; // 15s timeout cho TCP read

    // --- CẤU HÌNH ÂM THANH THỜI GIAN THỰC (PCM 16kHz, 16-bit, Mono) ---
    public static final float AUDIO_SAMPLE_RATE = 16000.0f;
    public static final int AUDIO_SAMPLE_SIZE_BITS = 16;
    public static final int AUDIO_CHANNELS = 1;
    public static final boolean AUDIO_SIGNED = true;
    public static final boolean AUDIO_BIG_ENDIAN = false;
    
    // 640 bytes = 20ms tại 16000Hz * 2 bytes/sample (16-bit) * 1 channel
    public static final int AUDIO_FRAME_SIZE_BYTES = 640;
    public static final int UDP_MAX_PACKET_SIZE = 1400; // Dưới chuẩn Ethernet MTU 1500 bytes để chống phân mảnh IP
    public static final byte AUDIO_PACKET_MAGIC = 0x56; // Ký tự 'V' (VKU)

    // --- JITTER BUFFER ---
    public static final int JITTER_BUFFER_TARGET_DELAY_MS = 50;
    public static final int JITTER_BUFFER_MAX_PACKETS = 30;

    // --- HTTP GIAO THỨC & BẢO MẬT ---
    public static final int HTTP_MAX_REQUEST_SIZE = 50 * 1024 * 1024; // 50MB tối đa
    public static final int FILE_CHUNK_SIZE_BYTES = 64 * 1024; // 64KB mỗi mảnh truyền tệp
    public static final String HTTP_CHARSET = "UTF-8";
    public static final String DEFAULT_WEB_ROOT = "webroot";

    // --- MÃ THỜI HẠN PHÒNG & TOKEN ---
    public static final int TOKEN_VALIDITY_SECONDS = 300; // Token tham gia có hiệu lực 5 phút
    public static final int MAX_ROOM_PARTICIPANTS = 50;
    public static final int MIN_PIN_LENGTH = 4;

    // --- BẢN BÁO CÁO & PHIÊN BẢN ---
    public static final String APP_NAME = "VKU Real-time Conference";
    public static final String APP_VERSION = "1.0.0";
}
