package vn.vku.dacs4;

import org.junit.jupiter.api.Test;
import vn.vku.dacs4.server.http.HttpRequest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

public class HttpRequestParserTest {

    @Test
    public void testParseGetRequest() throws IOException {
        String raw = "GET /api/rooms/list?page=1&limit=10 HTTP/1.1\r\n" +
                     "Host: localhost:8080\r\n" +
                     "Accept: application/json\r\n" +
                     "Accept-Language: vi-VN,vi;q=0.9\r\n\r\n";

        ByteArrayInputStream in = new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8));
        HttpRequest req = HttpRequest.parse(in);

        assertNotNull(req);
        assertEquals("GET", req.getMethod());
        assertEquals("/api/rooms/list", req.getPath());
        assertEquals("1", req.getQueryParam("page"));
        assertEquals("10", req.getQueryParam("limit"));
        assertEquals("localhost:8080", req.getHeader("Host"));
        assertEquals("vi-VN", req.getClientLocale());
    }

    @Test
    public void testParsePostRequestWithBody() throws IOException {
        String body = "{\"roomName\":\"Phòng 101\",\"roomPin\":\"1234\"}";
        byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);

        String raw = "POST /api/rooms/create HTTP/1.1\r\n" +
                     "Host: localhost:8080\r\n" +
                     "Content-Type: application/json\r\n" +
                     "Content-Length: " + bodyBytes.length + "\r\n\r\n" +
                     body;

        ByteArrayInputStream in = new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8));
        HttpRequest req = HttpRequest.parse(in);

        assertNotNull(req);
        assertEquals("POST", req.getMethod());
        assertEquals("/api/rooms/create", req.getPath());
        assertEquals(body, req.getBodyAsString());
    }
}
