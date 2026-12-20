package vn.vku.dacs4.server.http;

import vn.vku.dacs4.common.Constants;

import java.io.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Phân tích và lưu trữ chi tiết một yêu cầu HTTP Request theo chuẩn HTTP/1.1.
 * Trích xuất: Method, URI, Query Parameters, Headers, Body, Client Locale.
 */
public class HttpRequest {
    private String method;
    private String rawUri;
    private String path;
    private String httpVersion;
    private final Map<String, String> queryParams = new HashMap<>();
    private final Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private byte[] body = new byte[0];

    private HttpRequest() {
    }

    /**
     * Phân tích luồng InputStream từ Socket thành đối tượng HttpRequest.
     * Ném IOException nếu định dạng bản tin sai hoặc vượt quá kích thước cho phép.
     */
    public static HttpRequest parse(InputStream rawInput) throws IOException {
        BufferedInputStream in = new BufferedInputStream(rawInput);
        
        // 1. Đọc dòng yêu cầu đầu tiên (Request-Line)
        String requestLine = readLine(in);
        if (requestLine == null || requestLine.isBlank()) {
            return null; // Kết nối rỗng
        }

        String[] parts = requestLine.trim().split("\\s+");
        if (parts.length < 3) {
            throw new IOException("HTTP Request-Line sai định dạng: " + requestLine);
        }

        HttpRequest request = new HttpRequest();
        request.method = parts[0].toUpperCase();
        request.rawUri = parts[1];
        request.httpVersion = parts[2];

        // Tách Path và Query Parameters
        int queryIdx = request.rawUri.indexOf('?');
        if (queryIdx >= 0) {
            request.path = request.rawUri.substring(0, queryIdx);
            String queryString = request.rawUri.substring(queryIdx + 1);
            parseQueryString(queryString, request.queryParams);
        } else {
            request.path = request.rawUri;
        }
        request.path = URLDecoder.decode(request.path, StandardCharsets.UTF_8);

        // 2. Đọc các trường Header
        String headerLine;
        while ((headerLine = readLine(in)) != null && !headerLine.isEmpty()) {
            int colonIdx = headerLine.indexOf(':');
            if (colonIdx > 0) {
                String name = headerLine.substring(0, colonIdx).trim();
                String value = headerLine.substring(colonIdx + 1).trim();
                request.headers.put(name, value);
            }
        }

        // 3. Đọc Body nếu có Content-Length
        String contentLengthStr = request.headers.get("Content-Length");
        if (contentLengthStr != null) {
            try {
                int contentLength = Integer.parseInt(contentLengthStr.trim());
                if (contentLength > Constants.HTTP_MAX_REQUEST_SIZE) {
                    throw new IOException("Kích thước body vượt quá giới hạn cho phép: " + contentLength);
                }
                if (contentLength > 0) {
                    byte[] bodyBytes = new byte[contentLength];
                    int bytesRead = 0;
                    while (bytesRead < contentLength) {
                        int count = in.read(bodyBytes, bytesRead, contentLength - bytesRead);
                        if (count < 0) {
                            throw new EOFException("Dòng dữ liệu kết thúc trước khi đọc đủ Content-Length");
                        }
                        bytesRead += count;
                    }
                    request.body = bodyBytes;
                }
            } catch (NumberFormatException e) {
                throw new IOException("Giá trị Content-Length không hợp lệ: " + contentLengthStr);
            }
        }

        return request;
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\r') {
                int next = in.read();
                if (next == '\n' || next == -1) {
                    break;
                }
                baos.write(b);
                baos.write(next);
            } else if (b == '\n') {
                break;
            } else {
                baos.write(b);
            }
        }
        if (b == -1 && baos.size() == 0) {
            return null;
        }
        return baos.toString(StandardCharsets.UTF_8);
    }

    private static void parseQueryString(String query, Map<String, String> outParams) {
        String[] pairs = query.split("&");
        for (String pair : pairs) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String val = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                outParams.put(key, val);
            } else if (!pair.isEmpty()) {
                outParams.put(URLDecoder.decode(pair, StandardCharsets.UTF_8), "");
            }
        }
    }

    public String getMethod() {
        return method;
    }

    public String getPath() {
        return path;
    }

    public String getRawUri() {
        return rawUri;
    }

    public String getHttpVersion() {
        return httpVersion;
    }

    public String getHeader(String name) {
        return headers.get(name);
    }

    public Map<String, String> getHeaders() {
        return headers;
    }

    public String getQueryParam(String name) {
        return queryParams.get(name);
    }

    public Map<String, String> getQueryParams() {
        return queryParams;
    }

    public byte[] getBody() {
        return body;
    }

    public String getBodyAsString() {
        return new String(body, StandardCharsets.UTF_8);
    }

    public String getClientLocale() {
        String acceptLanguage = headers.get("Accept-Language");
        if (acceptLanguage != null && !acceptLanguage.isBlank()) {
            String primary = acceptLanguage.split(",")[0].trim();
            int semiIdx = primary.indexOf(';');
            if (semiIdx > 0) primary = primary.substring(0, semiIdx).trim();
            return primary;
        }
        return "vi-VN";
    }
}
