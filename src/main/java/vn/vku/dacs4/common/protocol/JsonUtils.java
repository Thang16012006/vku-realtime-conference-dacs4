package vn.vku.dacs4.common.protocol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.lang.reflect.Type;

/**
 * Tiện ích chuyển đổi đối tượng và chuỗi JSON bằng Google Gson.
 * Quản lý instance dùng chung duy nhất (Thread-safe) để tối ưu hiệu năng.
 */
public final class JsonUtils {
    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    private static final Gson PRETTY_GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .setPrettyPrinting()
            .create();

    private JsonUtils() {
    }

    public static String toJson(Object obj) {
        if (obj == null) return "{}";
        return GSON.toJson(obj);
    }

    public static String toPrettyJson(Object obj) {
        if (obj == null) return "{}";
        return PRETTY_GSON.toJson(obj);
    }

    public static <T> T fromJson(String json, Class<T> classOfT) {
        if (json == null || json.isBlank()) return null;
        try {
            return GSON.fromJson(json, classOfT);
        } catch (Exception e) {
            return null;
        }
    }

    public static <T> T fromJson(String json, Type typeOfT) {
        if (json == null || json.isBlank()) return null;
        try {
            return GSON.fromJson(json, typeOfT);
        } catch (Exception e) {
            return null;
        }
    }
}
