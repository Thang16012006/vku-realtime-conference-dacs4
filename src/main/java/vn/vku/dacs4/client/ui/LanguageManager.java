package vn.vku.dacs4.client.ui;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Quản lý ngôn ngữ hiển thị (i18n), từ điển giao diện song ngữ (Tiếng Việt & English),
 * và quản lý ngôn ngữ dịch mục tiêu (Target Translation Language) cho người dùng toàn cầu.
 */
public class LanguageManager {

    public enum Language {
        VIETNAMESE("Tiếng Việt", "vi", "VN", "🇻🇳"),
        ENGLISH("English", "en", "US", "🇺🇸");

        private final String displayName;
        private final String langCode;
        private final String defaultCountry;
        private final String flagEmoji;

        Language(String displayName, String langCode, String defaultCountry, String flagEmoji) {
            this.displayName = displayName;
            this.langCode = langCode;
            this.defaultCountry = defaultCountry;
            this.flagEmoji = flagEmoji;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getLangCode() {
            return langCode;
        }

        public String getDefaultCountry() {
            return defaultCountry;
        }

        public String getFlagEmoji() {
            return flagEmoji;
        }

        @Override
        public String toString() {
            return flagEmoji + " " + displayName;
        }
    }

    public static class TargetLanguageOption {
        private final String code;
        private final String name;
        private final String flag;

        public TargetLanguageOption(String code, String name, String flag) {
            this.code = code;
            this.name = name;
            this.flag = flag;
        }

        public String getCode() {
            return code;
        }

        public String getName() {
            return name;
        }

        public String getFlag() {
            return flag;
        }

        @Override
        public String toString() {
            return flag + " " + name;
        }
    }

    // Danh sách các ngôn ngữ nhận tin nhắn phổ biến
    public static final List<TargetLanguageOption> SUPPORTED_TARGET_LANGUAGES = List.of(
            new TargetLanguageOption("vi", "Tiếng Việt", "🇻🇳"),
            new TargetLanguageOption("en", "English", "🇺🇸"),
            new TargetLanguageOption("ja", "日本語 (Japanese)", "🇯🇵"),
            new TargetLanguageOption("ko", "한국어 (Korean)", "🇰🇷"),
            new TargetLanguageOption("zh-CN", "中文 (Chinese)", "🇨🇳"),
            new TargetLanguageOption("fr", "Français (French)", "🇫🇷"),
            new TargetLanguageOption("de", "Deutsch (German)", "🇩🇪")
    );

    public interface LanguageChangeListener {
        void onLanguageChanged(Language newLang);
    }

    private static Language currentLanguage = Language.VIETNAMESE;
    private static String targetLanguageCode = "vi"; // Ngôn ngữ người dùng muốn đọc tin nhắn
    private static final List<LanguageChangeListener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Map<String, Map<String, String>> DICTIONARY = new HashMap<>();

    static {
        Locale defaultLocale = Locale.getDefault();
        if ("en".equalsIgnoreCase(defaultLocale.getLanguage())) {
            currentLanguage = Language.ENGLISH;
            targetLanguageCode = "en";
        } else {
            currentLanguage = Language.VIETNAMESE;
            targetLanguageCode = "vi";
        }

        initUiStrings();
    }

    public static Language getCurrentLanguage() {
        return currentLanguage;
    }

    public static void setCurrentLanguage(Language language) {
        if (language != null && currentLanguage != language) {
            currentLanguage = language;
            // Tự động đổi ngôn ngữ nhận tin mặc định theo giao diện
            targetLanguageCode = language.getLangCode();
            for (LanguageChangeListener listener : LISTENERS) {
                try {
                    listener.onLanguageChanged(language);
                } catch (Exception ignored) {}
            }
        }
    }

    public static String getTargetLanguageCode() {
        return targetLanguageCode;
    }

    public static void setTargetLanguageCode(String code) {
        if (code != null && !code.isBlank()) {
            targetLanguageCode = code.trim().toLowerCase();
        }
    }

    public static void addListener(LanguageChangeListener listener) {
        if (listener != null && !LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(LanguageChangeListener listener) {
        LISTENERS.remove(listener);
    }

    public static String get(String key) {
        return get(key, key);
    }

    public static String get(String key, String defaultValue) {
        Map<String, String> langMap = DICTIONARY.get(currentLanguage.getLangCode());
        if (langMap != null && langMap.containsKey(key)) {
            return langMap.get(key);
        }
        // Fallback sang tiếng Anh nếu thiếu
        Map<String, String> enMap = DICTIONARY.get("en");
        if (enMap != null && enMap.containsKey(key)) {
            return enMap.get(key);
        }
        return defaultValue;
    }

    public static String getCountryEmoji(String countryCode) {
        if (countryCode == null) return "🌐";
        return switch (countryCode.toUpperCase()) {
            case "VN" -> "🇻🇳 VN";
            case "US" -> "🇺🇸 US";
            case "GB", "UK" -> "🇬🇧 UK";
            case "JP" -> "🇯🇵 JP";
            case "KR" -> "🇰🇷 KR";
            case "FR" -> "🇫🇷 FR";
            case "DE" -> "🇩🇪 DE";
            case "CN" -> "🇨🇳 CN";
            case "SG" -> "🇸🇬 SG";
            case "AU" -> "🇦🇺 AU";
            default -> "🌐 " + countryCode.toUpperCase();
        };
    }

    public static String detectSystemCountry() {
        String country = Locale.getDefault().getCountry();
        return (country == null || country.isBlank()) ? "VN" : country.toUpperCase();
    }

    private static void initUiStrings() {
        Map<String, String> vi = new HashMap<>();
        // Lobby UI
        vi.put("lobby.title", "HỘI THẢO TRỰC TUYẾN VKU");
        vi.put("lobby.subtitle", "Đồ án Cơ sở 4 • Hệ thống Video & Web Conference Thời gian thực");
        vi.put("lobby.server_card", "Thông tin kết nối & Người dùng");
        vi.put("lobby.server_ip", "Máy chủ IP:");
        vi.put("lobby.server_port", "Cổng Web HTTP:");
        vi.put("lobby.display_name", "Tên của bạn:");
        vi.put("lobby.country", "Khu vực / Quốc gia:");
        vi.put("lobby.mic_card", "Kiểm tra thiết bị âm thanh Micro");
        vi.put("lobby.btn_test_mic", "Thử giọng nói");
        vi.put("lobby.btn_stop_test", "Dừng kiểm tra");
        vi.put("lobby.tab_join", "Tham gia phòng");
        vi.put("lobby.tab_create", "Tạo phòng mới");
        vi.put("lobby.room_id", "Mã phòng (Room ID):");
        vi.put("lobby.room_pin", "Mã PIN bảo mật:");
        vi.put("lobby.room_name", "Tên phòng hội thảo:");
        vi.put("lobby.max_users", "Số người tối đa:");
        vi.put("lobby.btn_join", "Vào phòng họp ngay");
        vi.put("lobby.btn_create", "Tạo phòng mới");
        vi.put("lobby.language", "Ngôn ngữ:");
        vi.put("lobby.logout", "Đăng xuất");
        vi.put("lobby.guest_badge", "👤 Chế độ Khách");
        vi.put("lobby.btn_login_switch", "Đăng nhập");

        // Auth UI (Đăng nhập / Đăng ký SQLite)
        vi.put("auth.window_title", "Đăng nhập / Đăng ký - Hội thảo VKU");
        vi.put("auth.title", "ĐĂNG NHẬP HỆ THỐNG HỘI THẢO VKU");
        vi.put("auth.subtitle", "Xác thực tài khoản qua CSDL SQLite trên Máy chủ");
        vi.put("auth.server_card", "Kết nối Máy chủ xác thực");
        vi.put("auth.tab_login", "Đăng nhập");
        vi.put("auth.tab_register", "Đăng ký tài khoản");
        vi.put("auth.username", "Tên đăng nhập:");
        vi.put("auth.password", "Mật khẩu:");
        vi.put("auth.confirm_password", "Nhập lại mật khẩu:");
        vi.put("auth.display_name", "Tên hiển thị:");
        vi.put("auth.email", "Email (tùy chọn):");
        vi.put("auth.btn_login", "Đăng nhập ngay");
        vi.put("auth.btn_register", "Đăng ký & Vào sảnh chờ");
        vi.put("auth.btn_guest", "👤 Tiếp tục với tư cách Khách (Không cần tài khoản)");
        vi.put("auth.hint", "Tài khoản quản trị mẫu: admin / 123456");

        // Room UI
        vi.put("room.id_tag", "ID:");
        vi.put("room.btn_copy", "Sao chép ID");
        vi.put("room.copied_msg", "Đã sao chép mã phòng vào bộ nhớ tạm!");
        vi.put("room.member_count", "Thành viên: ");
        vi.put("room.chat_title", "Trò chuyện & Tài liệu");
        vi.put("room.auto_translate", "Dịch tự động");
        vi.put("room.target_lang_label", "Ngôn ngữ đọc:");
        vi.put("room.btn_send", "Gửi");
        vi.put("room.attach_tooltip", "Chia sẻ tệp tin / Tài liệu thuyết trình vào phòng họp");
        vi.put("room.mic_on", "🎙 Mic Bật");
        vi.put("room.mic_off", "🔇 Mic Tắt");
        vi.put("room.cam_on", "📹 Cam Bật");
        vi.put("room.cam_off", "🚫 Cam Tắt");
        vi.put("room.screen_share", "🖥 Trình chiếu");
        vi.put("room.screen_stop", "⏹ Dừng chiếu");
        vi.put("room.volume", "Loa:");
        vi.put("room.mute_all", "Tắt mic tất cả");
        vi.put("room.btn_leave", "Rời phòng");
        vi.put("room.leave_confirm", "Bạn có chắc chắn muốn rời khỏi phòng họp?");
        vi.put("room.host_badge", "Chủ tọa");
        vi.put("room.btn_kick", "Mời ra");
        vi.put("room.kick_confirm", "Bạn có chắc chắn muốn mời thành viên này ra khỏi phòng?");
        vi.put("room.kicked_msg", "Bạn đã bị Chủ tọa mời ra khỏi phòng họp.");
        vi.put("room.file_shared_notice", "vừa chia sẻ tệp tin");
        vi.put("room.download_prompt", "Bạn có muốn tải về máy ngay không?");
        vi.put("room.live_preview_title", "Màn hình Trình chiếu Trực tuyến - VKU Conference");
        vi.put("room.live_badge", "🔴 LIVE");
        vi.put("room.live_status", "Màn hình Trình chiếu Trực tuyến (HD)");
        vi.put("room.presenting_you", "Bạn (Đang phát cho toàn bộ phòng họp)");
        vi.put("room.presenting_member", "Thành viên phòng họp");
        vi.put("room.scale_hint", "Kéo giãn cửa sổ để phóng to/thu nhỏ màn hình");
        DICTIONARY.put("vi", vi);

        Map<String, String> en = new HashMap<>();
        // Lobby UI
        en.put("lobby.title", "VKU REAL-TIME ONLINE CONFERENCE");
        en.put("lobby.subtitle", "Capstone Project 4 • Real-time Video & Web Conference");
        en.put("lobby.server_card", "Connection & User Profile");
        en.put("lobby.server_ip", "Server IP:");
        en.put("lobby.server_port", "HTTP Web Port:");
        en.put("lobby.display_name", "Your Name:");
        en.put("lobby.country", "Region / Country:");
        en.put("lobby.mic_card", "Microphone Audio Hardware Test");
        en.put("lobby.btn_test_mic", "Test Microphone");
        en.put("lobby.btn_stop_test", "Stop Testing");
        en.put("lobby.tab_join", "Join Room");
        en.put("lobby.tab_create", "Create Room");
        en.put("lobby.room_id", "Room ID:");
        en.put("lobby.room_pin", "Security PIN:");
        en.put("lobby.room_name", "Conference Name:");
        en.put("lobby.max_users", "Max Participants:");
        en.put("lobby.btn_join", "Join Meeting Now");
        en.put("lobby.btn_create", "Create & Enter Room");
        en.put("lobby.language", "Language:");
        en.put("lobby.logout", "Logout");
        en.put("lobby.guest_badge", "👤 Guest Mode");
        en.put("lobby.btn_login_switch", "Sign In");

        // Auth UI (SQLite Login / Register)
        en.put("auth.window_title", "Login / Register - VKU Conference");
        en.put("auth.title", "VKU CONFERENCE ACCOUNT ACCESS");
        en.put("auth.subtitle", "Account authentication via Server SQLite Database");
        en.put("auth.server_card", "Authentication Server Connection");
        en.put("auth.tab_login", "Sign In");
        en.put("auth.tab_register", "Register Account");
        en.put("auth.username", "Username:");
        en.put("auth.password", "Password:");
        en.put("auth.confirm_password", "Confirm Password:");
        en.put("auth.display_name", "Display Name:");
        en.put("auth.email", "Email (optional):");
        en.put("auth.btn_login", "Sign In Now");
        en.put("auth.btn_register", "Register & Continue");
        en.put("auth.btn_guest", "👤 Continue as Guest (No Account Needed)");
        en.put("auth.hint", "Demo admin account: admin / 123456");

        // Room UI
        en.put("room.id_tag", "ID:");
        en.put("room.btn_copy", "Copy ID");
        en.put("room.copied_msg", "Copied Room ID to clipboard!");
        en.put("room.member_count", "Participants: ");
        en.put("room.chat_title", "Chat & Documents");
        en.put("room.auto_translate", "Auto-Translate");
        en.put("room.target_lang_label", "Read in:");
        en.put("room.btn_send", "Send");
        en.put("room.attach_tooltip", "Share presentation slide / document with the room");
        en.put("room.mic_on", "🎙 Mic On");
        en.put("room.mic_off", "🔇 Mic Off");
        en.put("room.cam_on", "📹 Cam On");
        en.put("room.cam_off", "🚫 Cam Off");
        en.put("room.screen_share", "🖥 Share Screen");
        en.put("room.screen_stop", "⏹ Stop Sharing");
        en.put("room.volume", "Volume:");
        en.put("room.mute_all", "Mute All");
        en.put("room.btn_leave", "Leave Room");
        en.put("room.leave_confirm", "Are you sure you want to leave the conference room?");
        en.put("room.host_badge", "Host");
        en.put("room.btn_kick", "Kick");
        en.put("room.kick_confirm", "Are you sure you want to remove this participant?");
        en.put("room.kicked_msg", "You were removed from the room by the Host.");
        en.put("room.file_shared_notice", "shared a file");
        en.put("room.download_prompt", "Do you want to download this file now?");
        en.put("room.live_preview_title", "Live Screen Share Stream - VKU Conference");
        en.put("room.live_badge", "🔴 LIVE");
        en.put("room.live_status", "Real-time Screen Presentation (HD)");
        en.put("room.presenting_you", "You (Broadcasting to entire room)");
        en.put("room.presenting_member", "Room Participant");
        en.put("room.scale_hint", "Resize window to scale presentation display");
        DICTIONARY.put("en", en);
    }
}
