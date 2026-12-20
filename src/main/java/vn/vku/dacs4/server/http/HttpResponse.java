package vn.vku.dacs4.server.http;

import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.protocol.JsonUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Tạo lập và định dạng phản hồi HTTP Response chuẩn theo RFC 2616.
 * Hỗ trợ các mã trạng thái thông dụng và các tiện ích trả về JSON, HTML, tệp tin nhị phân.
 */
public class HttpResponse {
    private int statusCode;
    private String statusText;
    private final Map<String, String> headers = new LinkedHashMap<>();
    private byte[] body = new byte[0];

    public HttpResponse(int statusCode, String statusText) {
        this.statusCode = statusCode;
        this.statusText = statusText;
        
        // Các header chuẩn mặc định
        setHeader("Server", Constants.APP_NAME + "/" + Constants.APP_VERSION);
        setHeader("Date", getServerHttpDate());
        setHeader("Access-Control-Allow-Origin", "*");
        setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization, Accept-Language, Range");
        setHeader("Access-Control-Expose-Headers", "Content-Range, Accept-Ranges, X-File-SHA256");
        setHeader("Connection", "close");
    }

    public static HttpResponse okJson(Object data) {
        HttpResponse res = new HttpResponse(200, "OK");
        String json = (data instanceof String) ? (String) data : JsonUtils.toJson(data);
        res.setHeader("Content-Type", "application/json; charset=UTF-8");
        res.setBody(json.getBytes(StandardCharsets.UTF_8));
        return res;
    }

    public static HttpResponse okHtml(String html) {
        HttpResponse res = new HttpResponse(200, "OK");
        res.setHeader("Content-Type", "text/html; charset=UTF-8");
        res.setBody(html.getBytes(StandardCharsets.UTF_8));
        return res;
    }

    public static HttpResponse okFile(byte[] fileData, String mimeType) {
        HttpResponse res = new HttpResponse(200, "OK");
        res.setHeader("Content-Type", mimeType);
        res.setHeader("Accept-Ranges", "bytes");
        res.setBody(fileData);
        return res;
    }

    public static HttpResponse partialContent(byte[] chunk, long start, long end, long totalSize, String mimeType) {
        HttpResponse res = new HttpResponse(206, "Partial Content");
        res.setHeader("Content-Type", mimeType);
        res.setHeader("Accept-Ranges", "bytes");
        res.setHeader("Content-Range", "bytes " + start + "-" + end + "/" + totalSize);
        res.setBody(chunk);
        return res;
    }

    public static HttpResponse badRequest(String message) {
        HttpResponse res = new HttpResponse(400, "Bad Request");
        Map<String, Object> err = Map.of("success", false, "error", message);
        res.setHeader("Content-Type", "application/json; charset=UTF-8");
        res.setBody(JsonUtils.toJson(err).getBytes(StandardCharsets.UTF_8));
        return res;
    }

    public static HttpResponse forbidden(String message) {
        HttpResponse res = new HttpResponse(403, "Forbidden");
        Map<String, Object> err = Map.of("success", false, "error", message);
        res.setHeader("Content-Type", "application/json; charset=UTF-8");
        res.setBody(JsonUtils.toJson(err).getBytes(StandardCharsets.UTF_8));
        return res;
    }

    public static HttpResponse notFound(String message) {
        HttpResponse res = new HttpResponse(404, "Not Found");
        Map<String, Object> err = Map.of("success", false, "error", message);
        res.setHeader("Content-Type", "application/json; charset=UTF-8");
        res.setBody(JsonUtils.toJson(err).getBytes(StandardCharsets.UTF_8));
        return res;
    }

    public static HttpResponse serverError(String message) {
        HttpResponse res = new HttpResponse(500, "Internal Server Error");
        Map<String, Object> err = Map.of("success", false, "error", message);
        res.setHeader("Content-Type", "application/json; charset=UTF-8");
        res.setBody(JsonUtils.toJson(err).getBytes(StandardCharsets.UTF_8));
        return res;
    }

    public void setHeader(String name, String value) {
        headers.put(name, value);
    }

    public void setBody(byte[] body) {
        this.body = (body != null) ? body : new byte[0];
        setHeader("Content-Length", String.valueOf(this.body.length));
    }

    /**
     * Xuất toàn bộ phản hồi HTTP bao gồm Header và Body ra luồng OutputStream của Socket.
     */
    public void send(OutputStream out) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(statusCode).append(" ").append(statusText).append("\r\n");
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            sb.append(entry.getKey()).append(": ").append(entry.getValue()).append("\r\n");
        }
        sb.append("\r\n");

        out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        if (body.length > 0) {
            out.write(body);
        }
        out.flush();
    }

    private static String getServerHttpDate() {
        SimpleDateFormat sdf = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("GMT"));
        return sdf.format(new Date());
    }
}
