package vn.vku.dacs4.server.http;

import com.google.gson.JsonObject;
import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.HashUtils;
import vn.vku.dacs4.common.model.MeetingRecord;
import vn.vku.dacs4.common.model.Room;
import vn.vku.dacs4.common.model.UserAccount;
import vn.vku.dacs4.common.protocol.JsonUtils;
import vn.vku.dacs4.common.protocol.MessageType;
import vn.vku.dacs4.common.protocol.ProtocolMessage;
import vn.vku.dacs4.server.core.ConferenceServer;
import vn.vku.dacs4.server.core.MeetingHistoryStore;
import vn.vku.dacs4.server.core.RoomManager;
import vn.vku.dacs4.server.core.UserDatabaseManager;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Máy chủ Web HTTP thuần Java (sử dụng ServerSocket) phục vụ:
 * - Dashboard quản trị & biểu đồ QoS thời gian thực
 * - RESTful API quản lý phòng họp, lịch sử cuộc họp & bản ghi âm WAV
 * - Kênh truyền tệp tin nâng cao (Chunking 64KB, HTTP Range Pause/Resume, xác thực SHA-256)
 */
public class SimpleHttpServer {
    private static final Logger LOGGER = Logger.getLogger(SimpleHttpServer.class.getName());

    private static class UploadSession {
        final String uploadId;
        final String roomId;
        final String safeFileName;
        final String storedFileName;
        final long expectedSize;
        final String expectedSha256;
        final String uploader;
        final Path tempPath;
        long receivedBytes;

        UploadSession(String uploadId, String roomId, String safeFileName, String storedFileName,
                      long expectedSize, String expectedSha256, String uploader, Path tempPath) {
            this.uploadId = uploadId;
            this.roomId = roomId;
            this.safeFileName = safeFileName;
            this.storedFileName = storedFileName;
            this.expectedSize = expectedSize;
            this.expectedSha256 = expectedSha256;
            this.uploader = uploader;
            this.tempPath = tempPath;
        }
    }

    private final int port;
    private final String webRoot;
    private final RoomManager roomManager;
    private final ConferenceServer conferenceServer;
    private final Path uploadDir;
    private final Path recordingsDir;
    private final Map<String, UploadSession> activeUploads = new ConcurrentHashMap<>();
    private final Map<String, String> fileSha256Cache = new ConcurrentHashMap<>();

    private ServerSocket serverSocket;
    private ExecutorService threadPool;
    private volatile boolean isRunning = false;

    public SimpleHttpServer(int port, String webRoot, RoomManager roomManager, ConferenceServer conferenceServer) {
        this.port = port;
        this.webRoot = webRoot;
        this.roomManager = roomManager;
        this.conferenceServer = conferenceServer;
        this.uploadDir = Paths.get("uploads").toAbsolutePath().normalize();
        this.recordingsDir = Paths.get("recordings").toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.uploadDir);
            Files.createDirectories(this.recordingsDir);
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Không thể tạo thư mục uploads/recordings", e);
        }
    }

    public synchronized void start() throws IOException {
        if (isRunning) return;

        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(port));

        threadPool = new ThreadPoolExecutor(
                8, 32, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(100),
                new ThreadPoolExecutor.CallerRunsPolicy()
        );

        isRunning = true;
        LOGGER.info("Web Server HTTP đang lắng nghe trên cổng: " + port);

        Thread acceptThread = new Thread(this::listenLoop, "Http-Accept-Thread");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    public synchronized void stop() {
        isRunning = false;
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "Lỗi khi đóng HTTP ServerSocket", e);
            }
        }
        if (threadPool != null && !threadPool.isShutdown()) {
            threadPool.shutdownNow();
        }
        LOGGER.info("Web Server HTTP đã dừng hoạt động.");
    }

    private void listenLoop() {
        while (isRunning && !serverSocket.isClosed()) {
            try {
                Socket clientSocket = serverSocket.accept();
                clientSocket.setSoTimeout(Constants.SO_TIMEOUT_MS);
                threadPool.submit(() -> handleClient(clientSocket));
            } catch (SocketException e) {
                if (!isRunning) break;
                LOGGER.warning("Ngoại lệ Socket HTTP accept: " + e.getMessage());
            } catch (Exception e) {
                if (!isRunning) break;
                LOGGER.log(Level.WARNING, "Lỗi tiếp nhận kết nối HTTP client", e);
            }
        }
    }

    private void handleClient(Socket socket) {
        try (socket;
             InputStream in = socket.getInputStream();
             OutputStream out = socket.getOutputStream()) {

            HttpRequest request = HttpRequest.parse(in);
            if (request == null) return;

            HttpResponse response;
            if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
                response = new HttpResponse(200, "OK");
            } else if (request.getPath().startsWith("/api/")) {
                response = handleApi(request);
            } else {
                response = handleStaticFile(request);
            }

            response.send(out);
        } catch (IOException e) {
            LOGGER.fine("HTTP Client connection closed: " + e.getMessage());
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Lỗi xử lý yêu cầu HTTP", e);
        }
    }

    private HttpResponse handleApi(HttpRequest req) {
        String path = req.getPath();
        String method = req.getMethod();

        try {
            // 0A. POST /api/auth/register (Đăng ký tài khoản mới vào CSDL SQLite)
            if ("/api/auth/register".equals(path) && "POST".equals(method)) {
                JsonObject body = JsonUtils.fromJson(req.getBodyAsString(), JsonObject.class);
                if (body == null || !body.has("username") || !body.has("password")) {
                    return HttpResponse.badRequest("Thiếu thông tin username hoặc password!");
                }
                String username = body.get("username").getAsString().trim();
                String password = body.get("password").getAsString();
                String displayName = body.has("displayName") ? body.get("displayName").getAsString().trim() : username;
                String email = body.has("email") ? body.get("email").getAsString().trim() : "";

                UserDatabaseManager userDb = conferenceServer.getUserDatabaseManager();
                UserDatabaseManager.AuthResult auth = userDb.register(username, password, displayName, email);
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("success", auth.success);
                res.put("message", auth.message);
                if (auth.success && auth.user != null) {
                    res.put("user", auth.user);
                    conferenceServer.log("INFO", "[SQLite] Đăng ký tài khoản mới: " + auth.user.getUsername() + " (" + auth.user.getDisplayName() + ")");
                    return HttpResponse.okJson(res);
                } else {
                    res.put("error", auth.message);
                    return HttpResponse.okJson(res);
                }
            }

            // 0B. POST /api/auth/login (Đăng nhập xác thực tài khoản qua SQLite)
            if ("/api/auth/login".equals(path) && "POST".equals(method)) {
                JsonObject body = JsonUtils.fromJson(req.getBodyAsString(), JsonObject.class);
                if (body == null || !body.has("username") || !body.has("password")) {
                    return HttpResponse.badRequest("Thiếu thông tin username hoặc password!");
                }
                String username = body.get("username").getAsString().trim();
                String password = body.get("password").getAsString();

                UserDatabaseManager userDb = conferenceServer.getUserDatabaseManager();
                UserDatabaseManager.AuthResult auth = userDb.login(username, password);
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("success", auth.success);
                res.put("message", auth.message);
                if (auth.success && auth.user != null) {
                    res.put("user", auth.user);
                    conferenceServer.log("INFO", "[SQLite] Tài khoản '" + auth.user.getUsername() + "' đăng nhập thành công (lần thứ " + auth.user.getLoginCount() + ").");
                    return HttpResponse.okJson(res);
                } else {
                    res.put("error", auth.message);
                    return HttpResponse.okJson(res);
                }
            }

            // 0C. GET /api/users/list (Lấy danh sách tài khoản đã đăng ký từ SQLite cho Dashboard)
            if ("/api/users/list".equals(path) && "GET".equals(method)) {
                UserDatabaseManager userDb = conferenceServer.getUserDatabaseManager();
                List<UserAccount> users = userDb.getAllUsers();
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("dbPath", userDb.getDbPath().toString());
                res.put("totalUsers", users.size());
                res.put("users", users);
                return HttpResponse.okJson(res);
            }

            // 0D. POST /api/users/delete (Xóa tài khoản trong bảng SQLite)
            if ("/api/users/delete".equals(path) && "POST".equals(method)) {
                JsonObject body = JsonUtils.fromJson(req.getBodyAsString(), JsonObject.class);
                if (body == null || !body.has("id")) {
                    return HttpResponse.badRequest("Thiếu id tài khoản cần xóa!");
                }
                long id = body.get("id").getAsLong();
                boolean deleted = conferenceServer.getUserDatabaseManager().deleteUser(id);
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("success", deleted);
                res.put("message", deleted ? "Đã xóa tài khoản ID=" + id : "Không thể xóa tài khoản (có thể là admin mặc định hoặc không tồn tại).");
                if (deleted) {
                    conferenceServer.log("INFO", "[SQLite] Đã xóa tài khoản ID=" + id);
                }
                return HttpResponse.okJson(res);
            }

            // 1. GET /api/rooms/list
            if ("/api/rooms/list".equals(path) && "GET".equals(method)) {
                List<Map<String, Object>> list = new ArrayList<>();
                for (Room r : roomManager.getAllRooms()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("roomId", r.getRoomId());
                    item.put("roomName", r.getRoomName());
                    item.put("participantCount", r.getParticipantCount());
                    item.put("maxParticipants", r.getMaxParticipants());
                    item.put("isFull", r.isFull());
                    item.put("waitingRoomEnabled", r.isWaitingRoomEnabled());
                    item.put("isRecording", r.isRecording());
                    item.put("createdAt", r.getCreatedAt());
                    list.add(item);
                }
                return HttpResponse.okJson(list);
            }

            // 2. POST /api/rooms/create
            if ("/api/rooms/create".equals(path) && "POST".equals(method)) {
                JsonObject body = JsonUtils.fromJson(req.getBodyAsString(), JsonObject.class);
                if (body == null || !body.has("roomName")) {
                    return HttpResponse.badRequest("Yêu cầu thiếu trường 'roomName'");
                }
                String roomName = body.get("roomName").getAsString().trim();
                String pin = body.has("roomPin") ? body.get("roomPin").getAsString().trim() : "";
                int max = body.has("maxParticipants") ? body.get("maxParticipants").getAsInt() : 20;
                boolean waitingRoom = body.has("waitingRoomEnabled") && body.get("waitingRoomEnabled").getAsBoolean();
                String hostName = body.has("hostName") ? body.get("hostName").getAsString().trim() : "Host";

                if (roomName.isBlank()) {
                    return HttpResponse.badRequest("Tên phòng không được để trống");
                }

                Room room = roomManager.createRoom(roomName, pin, max, "HOST");
                room.setWaitingRoomEnabled(waitingRoom);
                if (conferenceServer.getHistoryStore() != null) {
                    conferenceServer.getHistoryStore().startMeeting(room.getRoomId(), room.getRoomName(), hostName);
                }

                String hostToken = roomManager.generateJoinToken(room.getRoomId(), hostName, true);

                Map<String, Object> res = new LinkedHashMap<>();
                res.put("success", true);
                res.put("roomId", room.getRoomId());
                res.put("roomName", room.getRoomName());
                res.put("waitingRoomEnabled", waitingRoom);
                res.put("token", hostToken);
                res.put("tcpPort", conferenceServer.getTcpPort());
                res.put("udpPort", conferenceServer.getUdpPort());
                return HttpResponse.okJson(res);
            }

            // 3. POST /api/rooms/join
            if ("/api/rooms/join".equals(path) && "POST".equals(method)) {
                JsonObject body = JsonUtils.fromJson(req.getBodyAsString(), JsonObject.class);
                if (body == null || !body.has("roomId") || !body.has("displayName")) {
                    return HttpResponse.badRequest("Thiếu thông tin roomId hoặc displayName");
                }
                String roomId = body.get("roomId").getAsString().trim();
                String displayName = body.get("displayName").getAsString().trim();
                String pin = body.has("roomPin") ? body.get("roomPin").getAsString().trim() : "";

                Room room = roomManager.getRoom(roomId);
                if (room == null) {
                    return HttpResponse.notFound("Không tìm thấy phòng hội thảo với mã: " + roomId);
                }
                if (room.isFull()) {
                    return HttpResponse.badRequest("Phòng hội thảo đã đạt số lượng tối đa (" + room.getMaxParticipants() + ")");
                }
                if (!room.checkPin(pin)) {
                    return HttpResponse.forbidden("Mã PIN phòng hội thảo không chính xác!");
                }

                String token = roomManager.generateJoinToken(roomId, displayName, false);
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("success", true);
                res.put("roomId", roomId);
                res.put("roomName", room.getRoomName());
                res.put("displayName", displayName);
                res.put("waitingRoomEnabled", room.isWaitingRoomEnabled());
                res.put("token", token);
                res.put("tcpPort", conferenceServer.getTcpPort());
                res.put("udpPort", conferenceServer.getUdpPort());
                return HttpResponse.okJson(res);
            }

            // 4. GET /api/server/stats (kèm thông số QoS băng thông TCP/UDP)
            if ("/api/server/stats".equals(path) && "GET".equals(method)) {
                Runtime runtime = Runtime.getRuntime();
                long totalMem = runtime.totalMemory() / (1024 * 1024);
                long freeMem = runtime.freeMemory() / (1024 * 1024);
                long usedMem = totalMem - freeMem;

                Map<String, Object> stats = new LinkedHashMap<>();
                stats.put("status", "ONLINE");
                stats.put("uptimeSeconds", conferenceServer.getUptimeSeconds());
                stats.put("activeRooms", roomManager.getAllRooms().size());
                stats.put("totalClients", roomManager.getTotalClientsCount());
                stats.put("registeredUsers", conferenceServer.getUserDatabaseManager().getUserCount());
                stats.put("udpPacketsRelayed", conferenceServer.getUdpRelayedCount());
                stats.put("udpPacketsDropped", conferenceServer.getUdpDroppedCount());
                stats.put("udpPacketRatePerSec", conferenceServer.getUdpPacketRate());
                stats.put("udpBandwidthKBps", conferenceServer.getUdpBytesPerSec() / 1024.0);
                stats.put("tcpBandwidthKBps", conferenceServer.getTcpBytesPerSec() / 1024.0);
                stats.put("memoryUsedMb", usedMem);
                stats.put("memoryTotalMb", totalMem);
                stats.put("httpPort", port);
                stats.put("tcpPort", conferenceServer.getTcpPort());
                stats.put("udpPort", conferenceServer.getUdpPort());
                stats.put("discoveryPort", conferenceServer.getDiscoveryPort());
                return HttpResponse.okJson(stats);
            }

            // 5A. POST /api/files/upload/init (Khởi tạo phiên tải tệp phân mảnh 64KB + SHA-256)
            if ("/api/files/upload/init".equals(path) && "POST".equals(method)) {
                JsonObject body = JsonUtils.fromJson(req.getBodyAsString(), JsonObject.class);
                if (body == null || !body.has("roomId") || !body.has("fileName")) {
                    return HttpResponse.badRequest("Thiếu roomId hoặc fileName");
                }
                String roomId = body.get("roomId").getAsString().trim();
                String rawFileName = body.get("fileName").getAsString().trim();
                long fileSize = body.has("fileSize") ? body.get("fileSize").getAsLong() : 0;
                String sha256 = body.has("sha256") ? body.get("sha256").getAsString().trim() : "";
                String uploader = body.has("uploader") ? body.get("uploader").getAsString().trim() : "Thành viên";

                if (fileSize > Constants.HTTP_MAX_REQUEST_SIZE) {
                    return HttpResponse.badRequest("Kích thước tệp vượt quá 50MB!");
                }

                String safeFileName = Paths.get(rawFileName).getFileName().toString();
                String uploadId = UUID.randomUUID().toString().substring(0, 10);
                String storedFileName = uploadId.substring(0, 8) + "_" + safeFileName;
                Path tempPath = uploadDir.resolve(storedFileName + ".part").normalize();
                if (!tempPath.startsWith(uploadDir)) {
                    return HttpResponse.forbidden("Tên tệp không hợp lệ!");
                }

                Files.deleteIfExists(tempPath);
                Files.createFile(tempPath);

                UploadSession session = new UploadSession(uploadId, roomId, safeFileName, storedFileName, fileSize, sha256, uploader, tempPath);
                activeUploads.put(uploadId, session);

                Map<String, Object> res = new LinkedHashMap<>();
                res.put("success", true);
                res.put("uploadId", uploadId);
                res.put("chunkSize", Constants.FILE_CHUNK_SIZE_BYTES);
                return HttpResponse.okJson(res);
            }

            // 5B. POST /api/files/upload/chunk?uploadId=...&offset=...
            if ("/api/files/upload/chunk".equals(path) && "POST".equals(method)) {
                String uploadId = req.getQueryParam("uploadId");
                String offsetStr = req.getQueryParam("offset");
                UploadSession session = uploadId != null ? activeUploads.get(uploadId) : null;
                if (session == null) {
                    return HttpResponse.notFound("Phiên tải tệp không tồn tại: " + uploadId);
                }

                long offset = offsetStr != null ? Long.parseLong(offsetStr) : 0;
                byte[] chunk = req.getBody();
                synchronized (session) {
                    try (RandomAccessFile raf = new RandomAccessFile(session.tempPath.toFile(), "rw")) {
                        raf.seek(offset);
                        raf.write(chunk);
                    }
                    session.receivedBytes = Math.max(session.receivedBytes, offset + chunk.length);
                }

                Map<String, Object> res = new LinkedHashMap<>();
                res.put("success", true);
                res.put("receivedBytes", session.receivedBytes);
                return HttpResponse.okJson(res);
            }

            // 5C. POST /api/files/upload/complete?uploadId=...
            if ("/api/files/upload/complete".equals(path) && "POST".equals(method)) {
                String uploadId = req.getQueryParam("uploadId");
                UploadSession session = uploadId != null ? activeUploads.remove(uploadId) : null;
                if (session == null) {
                    return HttpResponse.notFound("Phiên tải tệp không tồn tại!");
                }

                String serverSha256 = HashUtils.sha256(session.tempPath);
                boolean shaMatched = session.expectedSha256.isEmpty() || session.expectedSha256.equalsIgnoreCase(serverSha256);
                if (!shaMatched) {
                    Files.deleteIfExists(session.tempPath);
                    return HttpResponse.badRequest("Lỗi toàn vẹn dữ liệu! Mã SHA-256 không khớp (Client: " + session.expectedSha256 + ", Server: " + serverSha256 + ")");
                }

                Path finalPath = uploadDir.resolve(session.storedFileName).normalize();
                Files.move(session.tempPath, finalPath, StandardCopyOption.REPLACE_EXISTING);
                long finalSize = Files.size(finalPath);
                fileSha256Cache.put(session.storedFileName, serverSha256);

                broadcastFileShared(session.roomId, session.storedFileName, session.safeFileName, finalSize, serverSha256, session.uploader);

                Map<String, Object> res = new LinkedHashMap<>();
                res.put("success", true);
                res.put("fileId", session.storedFileName);
                res.put("fileName", session.safeFileName);
                res.put("fileSize", finalSize);
                res.put("sha256", serverSha256);
                res.put("verified", true);
                return HttpResponse.okJson(res);
            }

            // 5D. POST /api/files/upload (Upload đơn giản giữ tương thích ngược)
            if ("/api/files/upload".equals(path) && "POST".equals(method)) {
                String roomId = req.getQueryParam("roomId");
                String rawFileName = req.getQueryParam("fileName");
                String uploader = req.getQueryParam("uploader");

                if (roomId == null || rawFileName == null) {
                    return HttpResponse.badRequest("Thiếu tham số roomId hoặc fileName");
                }

                byte[] fileBytes = req.getBody();
                if (fileBytes == null || fileBytes.length == 0) {
                    return HttpResponse.badRequest("Nội dung tệp rỗng!");
                }

                String safeFileName = Paths.get(rawFileName).getFileName().toString();
                String storedFileName = UUID.randomUUID().toString().substring(0, 8) + "_" + safeFileName;
                Path targetPath = uploadDir.resolve(storedFileName).normalize();

                if (!targetPath.startsWith(uploadDir)) {
                    return HttpResponse.forbidden("Tên tệp không hợp lệ!");
                }

                Files.write(targetPath, fileBytes);
                String sha256 = HashUtils.sha256(fileBytes);
                fileSha256Cache.put(storedFileName, sha256);

                broadcastFileShared(roomId, storedFileName, safeFileName, fileBytes.length, sha256, uploader != null ? uploader : "Thành viên");

                Map<String, Object> res = new LinkedHashMap<>();
                res.put("success", true);
                res.put("fileId", storedFileName);
                res.put("fileName", safeFileName);
                res.put("sha256", sha256);
                res.put("downloadUrl", "/api/files/download?fileId=" + storedFileName);
                return HttpResponse.okJson(res);
            }

            // 6. GET /api/files/download?fileId=... (Hỗ trợ HTTP Range cho Pause/Resume & X-File-SHA256)
            if ("/api/files/download".equals(path) && "GET".equals(method)) {
                String fileId = req.getQueryParam("fileId");
                if (fileId == null || fileId.isBlank()) {
                    return HttpResponse.badRequest("Thiếu tham số fileId");
                }

                Path filePath = uploadDir.resolve(fileId).normalize();
                if (!filePath.startsWith(uploadDir) || !Files.exists(filePath) || !Files.isRegularFile(filePath)) {
                    return HttpResponse.notFound("Không tìm thấy tệp tin được yêu cầu!");
                }

                String sha256 = fileSha256Cache.computeIfAbsent(fileId, k -> {
                    try { return HashUtils.sha256(filePath); } catch (Exception e) { return ""; }
                });
                String originalName = fileId.contains("_") ? fileId.substring(fileId.indexOf('_') + 1) : fileId;
                HttpResponse res = serveFileWithRange(req, filePath, getMimeType(filePath.toString()));
                res.setHeader("Content-Disposition", "attachment; filename=\"" + originalName + "\"");
                if (!sha256.isEmpty()) {
                    res.setHeader("X-File-SHA256", sha256);
                }
                return res;
            }

            // 7. GET /api/history/list (Danh sách lịch sử các cuộc họp đã & đang diễn ra)
            if ("/api/history/list".equals(path) && "GET".equals(method)) {
                MeetingHistoryStore store = conferenceServer.getHistoryStore();
                List<Map<String, Object>> result = new ArrayList<>();
                if (store != null) {
                    for (MeetingRecord rec : store.getAllMeetingsSorted()) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("meetingId", rec.meetingId);
                        item.put("roomId", rec.roomId);
                        item.put("roomName", rec.roomName);
                        item.put("hostName", rec.hostName);
                        item.put("startTime", rec.startTime);
                        item.put("endTime", rec.endTime);
                        item.put("durationSeconds", rec.getDurationSeconds());
                        item.put("active", rec.active);
                        item.put("participantCount", rec.participants.size());
                        item.put("chatCount", rec.chatMessages.size());
                        item.put("fileCount", rec.sharedFiles.size());
                        item.put("pollCount", rec.polls.size());
                        item.put("recordings", rec.recordings);
                        result.add(item);
                    }
                }
                return HttpResponse.okJson(result);
            }

            // 8. GET /api/history/detail?meetingId=...
            if ("/api/history/detail".equals(path) && "GET".equals(method)) {
                String meetingId = req.getQueryParam("meetingId");
                MeetingHistoryStore store = conferenceServer.getHistoryStore();
                MeetingRecord rec = (store != null) ? store.getMeetingById(meetingId) : null;
                if (rec == null) {
                    return HttpResponse.notFound("Không tìm thấy lịch sử cuộc họp: " + meetingId);
                }
                return HttpResponse.okJson(rec);
            }

            // 9. GET /api/recordings/download?file=... (Phát trực tiếp trên <audio> hỗ trợ tua Range)
            if ("/api/recordings/download".equals(path) && "GET".equals(method)) {
                String fileName = req.getQueryParam("file");
                if (fileName == null || fileName.isBlank()) {
                    return HttpResponse.badRequest("Thiếu tham số file");
                }
                Path recPath = recordingsDir.resolve(fileName).normalize();
                if (!recPath.startsWith(recordingsDir) || !Files.exists(recPath) || !Files.isRegularFile(recPath)) {
                    return HttpResponse.notFound("Không tìm thấy bản ghi âm: " + fileName);
                }
                HttpResponse res = serveFileWithRange(req, recPath, "audio/wav");
                if ("1".equals(req.getQueryParam("download"))) {
                    res.setHeader("Content-Disposition", "attachment; filename=\"" + recPath.getFileName().toString() + "\"");
                }
                return res;
            }

            return HttpResponse.notFound("API endpoint không tồn tại: " + path);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Lỗi nội bộ API: " + path, e);
            return HttpResponse.serverError("Lỗi xử lý API: " + e.getMessage());
        }
    }

    private void broadcastFileShared(String roomId, String storedFileName, String safeFileName, long fileSize, String sha256, String uploader) {
        if (conferenceServer.getHistoryStore() != null) {
            conferenceServer.getHistoryStore().recordSharedFile(roomId, storedFileName, safeFileName, fileSize, sha256, uploader);
        }

        if (conferenceServer.getTcpServer() != null) {
            String relativeDownloadPath = "/api/files/download?fileId=" + URLEncoder.encode(storedFileName, java.nio.charset.StandardCharsets.UTF_8);
            Map<String, Object> filePayload = new LinkedHashMap<>();
            filePayload.put("fileId", storedFileName);
            filePayload.put("fileName", safeFileName);
            filePayload.put("fileSize", fileSize);
            filePayload.put("sha256", sha256);
            filePayload.put("downloadUrl", relativeDownloadPath);
            filePayload.put("uploader", uploader);

            conferenceServer.getTcpServer().broadcastToRoom(
                    roomId,
                    ProtocolMessage.create(MessageType.FILE_SHARED, roomId, "SYSTEM", filePayload),
                    null
            );
        }
    }

    /**
     * Phục vụ tệp tin có hỗ trợ HTTP Range (bytes=start-end -> 206 Partial Content).
     * Giúp hỗ trợ Pause/Resume tải tệp và tua thanh phát âm thanh WAV trên trình duyệt.
     */
    private HttpResponse serveFileWithRange(HttpRequest req, Path filePath, String mimeType) throws IOException {
        long totalSize = Files.size(filePath);
        String rangeHeader = req.getHeader("Range");

        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            String rangeSpec = rangeHeader.substring("bytes=".length()).trim();
            int commaIdx = rangeSpec.indexOf(',');
            if (commaIdx > 0) rangeSpec = rangeSpec.substring(0, commaIdx);

            String[] parts = rangeSpec.split("-", -1);
            long start = parts[0].isEmpty() ? 0 : Long.parseLong(parts[0]);
            long end = (parts.length > 1 && !parts[1].isEmpty()) ? Long.parseLong(parts[1]) : (totalSize - 1);
            if (start < 0) start = 0;
            if (end >= totalSize) end = totalSize - 1;

            if (start <= end && start < totalSize) {
                int len = (int) (end - start + 1);
                byte[] chunk = new byte[len];
                try (RandomAccessFile raf = new RandomAccessFile(filePath.toFile(), "r")) {
                    raf.seek(start);
                    raf.readFully(chunk);
                }
                return HttpResponse.partialContent(chunk, start, end, totalSize, mimeType);
            }
        }

        byte[] fullData = Files.readAllBytes(filePath);
        return HttpResponse.okFile(fullData, mimeType);
    }

    private HttpResponse handleStaticFile(HttpRequest req) {
        String path = req.getPath();
        if ("/".equals(path) || path.isBlank()) {
            path = "/dashboard.html";
        }

        try {
            Path rootPath = Paths.get(webRoot).toAbsolutePath().normalize();
            Path requestedPath = rootPath.resolve(path.startsWith("/") ? path.substring(1) : path).normalize();

            if (!requestedPath.startsWith(rootPath)) {
                LOGGER.warning("Phát hiện hành vi Path Traversal nguy hiểm: " + path);
                return HttpResponse.forbidden("Từ chối truy cập đường dẫn không an toàn!");
            }

            if (Files.exists(requestedPath) && Files.isRegularFile(requestedPath)) {
                byte[] content = Files.readAllBytes(requestedPath);
                String mimeType = getMimeType(requestedPath.toString());
                return HttpResponse.okFile(content, mimeType);
            }

            String resourcePath = "webroot" + (path.startsWith("/") ? path : "/" + path);
            try (InputStream is = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
                if (is != null) {
                    byte[] content = is.readAllBytes();
                    String mimeType = getMimeType(path);
                    return HttpResponse.okFile(content, mimeType);
                }
            }

            return HttpResponse.notFound("Không tìm thấy tệp tài nguyên: " + path);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Lỗi đọc tệp tĩnh: " + path, e);
            return HttpResponse.serverError("Lỗi đọc tài nguyên: " + e.getMessage());
        }
    }

    private String getMimeType(String filename) {
        String lower = filename.toLowerCase();
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html; charset=UTF-8";
        if (lower.endsWith(".css")) return "text/css; charset=UTF-8";
        if (lower.endsWith(".js")) return "application/javascript; charset=UTF-8";
        if (lower.endsWith(".json")) return "application/json; charset=UTF-8";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (lower.endsWith(".txt")) return "text/plain; charset=UTF-8";
        return "application/octet-stream";
    }
}
