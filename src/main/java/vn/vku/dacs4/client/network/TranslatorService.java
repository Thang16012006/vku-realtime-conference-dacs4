package vn.vku.dacs4.client.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dịch vụ Dịch thuật Tự động Hai chiều (Bidirectional Auto-Translation Service).
 * Sử dụng endpoint mở Google Translate (client=gtx) hoạt động độc lập, không cần API Key,
 * tự động nhận diện ngôn ngữ nguồn (sl=auto), dịch bất đồng bộ qua Background Thread Pool
 * và tích hợp bộ đệm nhớ (Cache) để tối ưu hiệu năng mạng.
 */
public class TranslatorService {
    private static final Logger LOGGER = Logger.getLogger(TranslatorService.class.getName());

    // Pool xử lý dịch ngầm độc lập để không làm đơ giật giao diện Swing
    private static final ExecutorService TRANSLATE_EXECUTOR = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "VKU-Translator-Worker");
        t.setDaemon(true);
        return t;
    });

    // Bộ nhớ đệm lưu kết quả dịch (Key: "targetLang:originalText")
    private static final Map<String, TranslationResult> CACHE = new ConcurrentHashMap<>();

    /**
     * Đối tượng chứa kết quả dịch thuật hoàn chỉnh.
     */
    public static class TranslationResult {
        private final String originalText;
        private final String translatedText;
        private final String detectedSourceLang;
        private final String targetLang;
        private final boolean success;

        public TranslationResult(String originalText, String translatedText, String detectedSourceLang, String targetLang, boolean success) {
            this.originalText = originalText;
            this.translatedText = translatedText;
            this.detectedSourceLang = detectedSourceLang != null ? detectedSourceLang.toLowerCase() : "auto";
            this.targetLang = targetLang != null ? targetLang.toLowerCase() : "vi";
            this.success = success;
        }

        public String getOriginalText() {
            return originalText;
        }

        public String getTranslatedText() {
            return translatedText;
        }

        public String getDetectedSourceLang() {
            return detectedSourceLang;
        }

        public String getTargetLang() {
            return targetLang;
        }

        public boolean isSuccess() {
            return success;
        }

        /**
         * Kiểm tra xem ngôn ngữ gốc và ngôn ngữ đích có trùng nhau không.
         * Ví dụ: Người Anh gửi tin tiếng Anh và bạn đang để Target là English -> Không cần hiện dòng dịch thừa thãi.
         */
        public boolean isSameLanguage() {
            if (detectedSourceLang == null || targetLang == null) return false;
            // Xử lý chuẩn mã ngôn ngữ (vi, en, ja, ko, zh-cn)
            String src = detectedSourceLang.split("[-_]")[0];
            String tgt = targetLang.split("[-_]")[0];
            return src.equalsIgnoreCase(tgt);
        }

        /**
         * Lấy nhãn hiển thị cho dòng dịch (ví dụ: "[EN]", "[VI]", "[JA]").
         */
        public String getTargetBadge() {
            return "[" + targetLang.toUpperCase() + "]";
        }
    }

    /**
     * Dịch bất đồng bộ một câu văn bản sang ngôn ngữ mục tiêu (Target Language).
     *
     * @param text       Nội dung tin nhắn cần dịch
     * @param targetLang Mã ngôn ngữ người nhận muốn đọc (vd: "en", "vi", "ja", "ko", "zh-CN", "fr")
     * @return CompletableFuture chứa kết quả dịch TranslationResult
     */
    public static CompletableFuture<TranslationResult> translateAsync(String text, String targetLang) {
        return CompletableFuture.supplyAsync(() -> translateSync(text, targetLang), TRANSLATE_EXECUTOR);
    }

    /**
     * Hàm dịch đồng bộ (Blocking call - nên gọi từ worker thread).
     */
    public static TranslationResult translateSync(String text, String targetLang) {
        if (text == null || text.isBlank()) {
            return new TranslationResult(text, "", "auto", targetLang, false);
        }

        final String cleanText = text.trim();
        final String cleanTarget = (targetLang == null || targetLang.isBlank()) ? "vi" : targetLang.trim();
        final String cacheKey = cleanTarget + ":" + cleanText;

        // 1. Kiểm tra bộ nhớ cache
        TranslationResult cached = CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        // 2. Gọi Google Translate API (client=gtx)
        try {
            String encodedQuery = URLEncoder.encode(cleanText, StandardCharsets.UTF_8);
            String urlStr = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=" 
                    + cleanTarget + "&dt=t&q=" + encodedQuery;

            URL url = URI.create(urlStr).toURL();
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);

            int code = conn.getResponseCode();
            if (code == 200) {
                StringBuilder response = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                }

                // Parse cấu trúc JSON của Google Translate gtx:
                // [[["Translated Sentence","Original Sentence",null,null,1],...],null,"vi",...]
                JsonElement rootElement = JsonParser.parseString(response.toString());
                if (rootElement.isJsonArray()) {
                    JsonArray rootArray = rootElement.getAsJsonArray();
                    StringBuilder translatedSb = new StringBuilder();

                    // Ghép tất cả các câu dịch ở mảng đầu tiên
                    if (rootArray.size() > 0 && rootArray.get(0).isJsonArray()) {
                        JsonArray sentences = rootArray.get(0).getAsJsonArray();
                        for (JsonElement item : sentences) {
                            if (item.isJsonArray() && item.getAsJsonArray().size() > 0) {
                                JsonElement piece = item.getAsJsonArray().get(0);
                                if (!piece.isJsonNull()) {
                                    translatedSb.append(piece.getAsString());
                                }
                            }
                        }
                    }

                    // Lấy mã ngôn ngữ nguồn Google tự phát hiện (ở vị trí index 2)
                    String detectedSource = "auto";
                    if (rootArray.size() > 2 && !rootArray.get(2).isJsonNull()) {
                        detectedSource = rootArray.get(2).getAsString();
                    }

                    String finalTranslated = translatedSb.toString().trim();
                    if (finalTranslated.isEmpty()) {
                        finalTranslated = cleanText;
                    }

                    TranslationResult result = new TranslationResult(cleanText, finalTranslated, detectedSource, cleanTarget, true);
                    CACHE.put(cacheKey, result);
                    return result;
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Không thể kết nối dịch thuật Google API: " + e.getMessage());
        }

        // 3. Fallback nếu không có mạng: trả về nguyên bản
        return new TranslationResult(cleanText, cleanText, "auto", cleanTarget, false);
    }
}
