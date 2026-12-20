package vn.vku.dacs4.server.tcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import vn.vku.dacs4.common.model.ChatMessage;
import vn.vku.dacs4.common.model.Participant;
import vn.vku.dacs4.common.model.PollData;
import vn.vku.dacs4.common.model.Room;
import vn.vku.dacs4.common.protocol.JsonUtils;
import vn.vku.dacs4.common.protocol.MessageType;
import vn.vku.dacs4.common.protocol.ProtocolMessage;
import vn.vku.dacs4.server.core.ConferenceServer;
import vn.vku.dacs4.server.core.MeetingHistoryStore;
import vn.vku.dacs4.server.core.RoomManager;
import vn.vku.dacs4.server.udp.RoomAudioRecorder;
import vn.vku.dacs4.server.udp.UdpMediaServer;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Xử lý kết nối TCP chuyên biệt cho từng Client (Multi-threading).
 * Hỗ trợ đầy đủ: Phòng chờ duyệt (Waiting Room), Bình chọn trực tiếp (Live Poll),
 * Ghi âm cuộc họp phía Server, Chia sẻ màn hình, Chat & lưu Lịch sử cuộc họp.
 */
public class TcpClientHandler implements Runnable {
    private static final Logger LOGGER = Logger.getLogger(TcpClientHandler.class.getName());

    private final Socket socket;
    private final TcpSignalingServer server;
    private final RoomManager roomManager;
    private BufferedReader in;
    private BufferedWriter out;

    private String userId;
    private String roomId;
    private String pendingId;
    private String pendingRoomId;
    private Participant participant;
    private volatile boolean isRunning = true;

    public TcpClientHandler(Socket socket, TcpSignalingServer server, RoomManager roomManager) {
        this.socket = socket;
        this.server = server;
        this.roomManager = roomManager;
    }

    @Override
    public void run() {
        try {
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

            String line;
            while (isRunning && (line = in.readLine()) != null) {
                if (line.isBlank()) continue;
                server.recordTcpBytes(line.length() + 1L);
                ProtocolMessage message = ProtocolMessage.deserialize(line);
                if (message != null) {
                    processMessage(message);
                }
            }
        } catch (IOException e) {
            LOGGER.fine("Client TCP ngắt kết nối: " + (participant != null ? participant.getDisplayName() : socket.getRemoteSocketAddress()));
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Lỗi bất thường trong xử lý kết nối TCP", e);
        } finally {
            cleanup();
        }
    }

    private void processMessage(ProtocolMessage msg) {
        MessageType type = msg.getType();
        if (type == null) return;

        switch (type) {
            case JOIN_REQUEST -> handleJoinRequest(msg);
            case CHAT_MESSAGE -> handleChatMessage(msg);
            case STATE_CHANGE -> handleStateChange(msg);
            case SCREEN_FRAME -> handleScreenFrame(msg);
            case VIDEO_FRAME -> handleVideoFrame(msg);
            case HOST_COMMAND -> handleHostCommand(msg);
            case POLL_CREATE -> handlePollCreate(msg);
            case POLL_VOTE -> handlePollVote(msg);
            case POLL_CLOSE -> handlePollClose(msg);
            case PING -> send(new ProtocolMessage(MessageType.PONG, roomId, userId, msg.getPayload()));
            default -> LOGGER.warning("Không hỗ trợ loại bản tin TCP: " + type);
        }
    }

    private void handleJoinRequest(ProtocolMessage msg) {
        JsonObject data = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
        if (data == null) {
            send(ProtocolMessage.create(MessageType.JOIN_REJECTED, null, null, "Dữ liệu yêu cầu không hợp lệ"));
            close();
            return;
        }

        String targetRoomId = msg.getRoomId();
        String token = data.has("token") ? data.get("token").getAsString() : null;
        int udpPort = data.has("udpPort") ? data.get("udpPort").getAsInt() : 0;
        String countryCode = data.has("countryCode") ? data.get("countryCode").getAsString() : "VN";
        String requestedName = data.has("displayName") ? data.get("displayName").getAsString().trim() : "";

        RoomManager.TokenInfo tokenInfo = roomManager.validateAndConsumeToken(token, targetRoomId);
        if (tokenInfo == null) {
            send(ProtocolMessage.create(MessageType.JOIN_REJECTED, targetRoomId, null, "Mã Token không hợp lệ hoặc đã hết hạn!"));
            close();
            return;
        }

        Room room = roomManager.getRoom(targetRoomId);
        if (room == null || room.isFull()) {
            send(ProtocolMessage.create(MessageType.JOIN_REJECTED, targetRoomId, null, "Phòng hội thảo không tồn tại hoặc đã đầy!"));
            close();
            return;
        }

        String finalDisplayName = !requestedName.isEmpty() ? requestedName : tokenInfo.getDisplayName();

        // Nếu bật Phòng chờ duyệt và người tham gia không phải Chủ tọa (và đã có Chủ tọa trong phòng)
        boolean hasHostInRoom = room.getParticipantList().stream().anyMatch(Participant::isHost);
        if (room.isWaitingRoomEnabled() && !tokenInfo.isHost() && hasHostInRoom) {
            this.pendingId = "W-" + UUID.randomUUID().toString().substring(0, 6);
            this.pendingRoomId = targetRoomId;

            TcpSignalingServer.WaitingEntry entry = new TcpSignalingServer.WaitingEntry(
                    pendingId, targetRoomId, finalDisplayName, countryCode, udpPort, this
            );
            server.addWaitingClient(entry);

            Map<String, Object> waitInfo = new LinkedHashMap<>();
            waitInfo.put("status", "WAITING");
            waitInfo.put("pendingId", pendingId);
            waitInfo.put("roomId", targetRoomId);
            waitInfo.put("roomName", room.getRoomName());
            waitInfo.put("message", "Phòng họp đang bật Phòng chờ. Vui lòng đợi Chủ tọa phê duyệt...");
            send(ProtocolMessage.create(MessageType.WAITING_ROOM_STATUS, targetRoomId, pendingId, waitInfo));

            logServer("INFO", "Người dùng [" + finalDisplayName + "] đang đợi Chủ tọa duyệt tại phòng chờ " + targetRoomId);
            return;
        }

        admitToRoom(room, finalDisplayName, tokenInfo.isHost(), udpPort, countryCode);
    }

    /**
     * Hoàn tất thủ tục cho phép Client chính thức vào phòng (dùng cho cả vào trực tiếp và sau khi Host duyệt).
     */
    public synchronized void admitToRoom(Room room, String displayName, boolean isHost, int udpPort, String countryCode) {
        if (!isRunning) return;
        this.pendingId = null;
        this.pendingRoomId = null;

        if (room.isFull()) {
            send(ProtocolMessage.create(MessageType.JOIN_REJECTED, room.getRoomId(), null, "Phòng hội thảo đã đầy!"));
            close();
            return;
        }

        this.userId = UUID.randomUUID().toString().substring(0, 8);
        this.roomId = room.getRoomId();
        String clientIp = socket.getInetAddress().getHostAddress();

        this.participant = new Participant(userId, displayName, clientIp, socket.getPort(), udpPort, isHost, countryCode);
        boolean added = room.addParticipant(this.participant);
        if (!added) {
            send(ProtocolMessage.create(MessageType.JOIN_REJECTED, roomId, null, "Không thể thêm vào phòng!"));
            close();
            return;
        }

        server.registerClient(userId, this);

        // Ghi nhận vào kho Lịch sử cuộc họp
        MeetingHistoryStore history = getHistoryStore();
        if (history != null) {
            history.recordParticipantJoin(roomId, room.getRoomName(), this.participant);
        }

        // Phản hồi JOIN_SUCCESS kèm trạng thái phòng (Waiting Room, Recording, danh sách thành viên)
        Map<String, Object> successPayload = new LinkedHashMap<>();
        successPayload.put("userId", userId);
        successPayload.put("displayName", participant.getDisplayName());
        successPayload.put("isHost", participant.isHost());
        successPayload.put("roomName", room.getRoomName());
        successPayload.put("waitingRoomEnabled", room.isWaitingRoomEnabled());
        successPayload.put("isRecording", room.isRecording());
        successPayload.put("participants", room.getParticipantList());
        send(ProtocolMessage.create(MessageType.JOIN_SUCCESS, roomId, userId, successPayload));

        // Gửi các cuộc bình chọn đang mở (nếu có) cho người mới vào
        for (PollData poll : room.getPolls().values()) {
            if (!poll.isClosed()) {
                send(ProtocolMessage.create(MessageType.POLL_UPDATE, roomId, "SYSTEM", poll));
            }
        }

        // Nếu là Chủ tọa, đồng bộ danh sách phòng chờ
        if (isHost) {
            server.notifyHostsWaitingList(roomId);
        }

        // Báo hiệu cho các thành viên khác biết có người mới vào
        server.broadcastToRoom(roomId, ProtocolMessage.create(MessageType.USER_JOINED, roomId, userId, participant), userId);
        logServer("INFO", "Người dùng [" + participant.getDisplayName() + "] đã vào phòng " + roomId + " từ IP " + clientIp);
    }

    private void handleChatMessage(ProtocolMessage msg) {
        if (roomId == null || participant == null) return;

        ChatMessage chat = JsonUtils.fromJson(msg.getPayload(), ChatMessage.class);
        if (chat == null || chat.getContent() == null || chat.getContent().isBlank()) return;

        chat.setRoomId(roomId);
        chat.setSenderId(userId);
        chat.setSenderName(participant.getDisplayName());
        chat.setTimestamp(System.currentTimeMillis());

        MeetingHistoryStore history = getHistoryStore();
        if (history != null) {
            history.recordChatMessage(roomId, chat.getSenderName(), chat.getContent(), chat.getTimestamp());
        }

        server.broadcastToRoom(roomId, ProtocolMessage.create(MessageType.CHAT_MESSAGE, roomId, userId, chat), null);
    }

    private void handleStateChange(ProtocolMessage msg) {
        if (participant == null || roomId == null) return;

        JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
        if (obj == null) return;

        if (obj.has("isMicMuted")) {
            participant.setMicMuted(obj.get("isMicMuted").getAsBoolean());
        }
        if (obj.has("isCamMuted")) {
            participant.setCamMuted(obj.get("isCamMuted").getAsBoolean());
        }

        server.broadcastToRoom(roomId, ProtocolMessage.create(MessageType.STATE_CHANGE, roomId, userId, participant), userId);
    }

    private void handleScreenFrame(ProtocolMessage msg) {
        if (roomId == null || participant == null) return;
        server.broadcastToRoom(roomId, msg, userId);
    }

    private void handleVideoFrame(ProtocolMessage msg) {
        if (roomId == null || participant == null) return;
        ProtocolMessage relay = new ProtocolMessage(MessageType.VIDEO_FRAME, roomId, userId, msg.getPayload());
        server.broadcastToRoom(roomId, relay, userId);
    }

    private void handleHostCommand(ProtocolMessage msg) {
        if (participant == null || !participant.isHost() || roomId == null) {
            send(ProtocolMessage.create(MessageType.ERROR, roomId, userId, "Chỉ Chủ tọa mới có quyền thực hiện lệnh này!"));
            return;
        }

        JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
        if (obj == null || !obj.has("action")) return;

        String action = obj.get("action").getAsString();
        Room room = roomManager.getRoom(roomId);
        if (room == null) return;

        switch (action.toUpperCase()) {
            case "MUTE_ALL" -> {
                for (Participant p : room.getParticipantList()) {
                    if (!p.getUserId().equals(userId)) {
                        p.setMicMuted(true);
                        server.broadcastToRoom(roomId, ProtocolMessage.create(MessageType.STATE_CHANGE, roomId, p.getUserId(), p), null);
                    }
                }
                logServer("INFO", "Chủ tọa đã tắt mic toàn bộ phòng: " + roomId);
            }
            case "KICK" -> {
                String targetId = obj.has("targetUserId") ? obj.get("targetUserId").getAsString() : null;
                if (targetId != null && !targetId.equals(userId)) {
                    server.kickUser(targetId, "Bạn đã được Chủ tọa mời ra khỏi phòng họp.");
                }
            }
            case "TOGGLE_WAITING_ROOM" -> {
                boolean enabled = obj.has("enabled") ? obj.get("enabled").getAsBoolean() : !room.isWaitingRoomEnabled();
                room.setWaitingRoomEnabled(enabled);
                server.notifyHostsWaitingList(roomId);
                logServer("INFO", "Phòng " + roomId + " đã " + (enabled ? "BẬT" : "TẮT") + " chế độ Phòng chờ duyệt.");
            }
            case "APPROVE_USER" -> {
                String targetPendingId = obj.has("pendingId") ? obj.get("pendingId").getAsString() : null;
                TcpSignalingServer.WaitingEntry entry = server.removeWaitingClient(roomId, targetPendingId);
                if (entry != null) {
                    entry.handler.admitToRoom(room, entry.displayName, false, entry.udpPort, entry.countryCode);
                    logServer("INFO", "Chủ tọa đã DUYỆT [" + entry.displayName + "] vào phòng " + roomId);
                }
            }
            case "DENY_USER" -> {
                String targetPendingId = obj.has("pendingId") ? obj.get("pendingId").getAsString() : null;
                TcpSignalingServer.WaitingEntry entry = server.removeWaitingClient(roomId, targetPendingId);
                if (entry != null) {
                    entry.handler.send(ProtocolMessage.create(MessageType.JOIN_REJECTED, roomId, null, "Chủ tọa đã từ chối yêu cầu tham gia phòng họp."));
                    entry.handler.close();
                    logServer("INFO", "Chủ tọa đã TỪ CHỐI [" + entry.displayName + "] vào phòng " + roomId);
                }
            }
            case "START_RECORDING" -> handleStartRecording(room);
            case "STOP_RECORDING" -> handleStopRecording(room);
        }
    }

    private void handleStartRecording(Room room) {
        ConferenceServer cs = server.getConferenceServer();
        UdpMediaServer udp = cs != null ? cs.getUdpServer() : null;
        if (udp == null) return;

        boolean ok = udp.startRecording(room.getRoomId());
        if (ok) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("isRecording", true);
            payload.put("startedAt", System.currentTimeMillis());
            payload.put("message", "Chủ tọa đã bắt đầu ghi âm cuộc họp (.wav).");
            server.broadcastToRoom(room.getRoomId(), ProtocolMessage.create(MessageType.RECORDING_STATE, room.getRoomId(), "SYSTEM", payload), null);
            logServer("INFO", "Bắt đầu ghi âm cuộc họp phòng " + room.getRoomId());
        }
    }

    private void handleStopRecording(Room room) {
        ConferenceServer cs = server.getConferenceServer();
        UdpMediaServer udp = cs != null ? cs.getUdpServer() : null;
        if (udp == null) return;

        RoomAudioRecorder.RecordingResult result = udp.stopRecording(room.getRoomId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("isRecording", false);
        if (result != null) {
            MeetingHistoryStore history = getHistoryStore();
            if (history != null) {
                history.recordAudioRecording(room.getRoomId(), result.fileName, result.fileSize, result.durationSeconds);
            }
            payload.put("fileName", result.fileName);
            payload.put("durationSeconds", result.durationSeconds);
            payload.put("fileSize", result.fileSize);
            payload.put("message", "Đã lưu bản ghi âm cuộc họp [" + result.fileName + " - " + result.durationSeconds + "s]. Có thể nghe lại trên Web Dashboard!");
            logServer("INFO", "Đã lưu ghi âm phòng " + room.getRoomId() + ": " + result.fileName);
        } else {
            payload.put("message", "Đã dừng ghi âm cuộc họp.");
        }
        server.broadcastToRoom(room.getRoomId(), ProtocolMessage.create(MessageType.RECORDING_STATE, room.getRoomId(), "SYSTEM", payload), null);
    }

    // --- BÌNH CHỌN TRỰC TIẾP (LIVE POLL) ---
    private void handlePollCreate(ProtocolMessage msg) {
        if (roomId == null || participant == null || !participant.isHost()) return;
        Room room = roomManager.getRoom(roomId);
        if (room == null) return;

        JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
        if (obj == null || !obj.has("question") || !obj.has("options")) return;

        String question = obj.get("question").getAsString().trim();
        List<String> options = new ArrayList<>();
        JsonArray arr = obj.getAsJsonArray("options");
        for (JsonElement el : arr) {
            String opt = el.getAsString().trim();
            if (!opt.isEmpty()) options.add(opt);
        }
        if (question.isEmpty() || options.size() < 2) return;

        String pollId = "POLL-" + UUID.randomUUID().toString().substring(0, 6);
        PollData poll = new PollData(pollId, roomId, question, participant.getDisplayName(), options);
        room.addPoll(poll);

        MeetingHistoryStore history = getHistoryStore();
        if (history != null) history.recordOrUpdatePoll(roomId, poll);

        server.broadcastToRoom(roomId, ProtocolMessage.create(MessageType.POLL_UPDATE, roomId, userId, poll), null);
        logServer("INFO", "Chủ tọa tạo bình chọn mới tại phòng " + roomId + ": " + question);
    }

    private void handlePollVote(ProtocolMessage msg) {
        if (roomId == null || participant == null) return;
        Room room = roomManager.getRoom(roomId);
        if (room == null) return;

        JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
        if (obj == null || !obj.has("pollId") || !obj.has("optionIndex")) return;

        String pollId = obj.get("pollId").getAsString();
        int optionIndex = obj.get("optionIndex").getAsInt();
        PollData poll = room.getPoll(pollId);
        if (poll == null || poll.isClosed()) return;

        poll.castVote(userId, optionIndex);

        MeetingHistoryStore history = getHistoryStore();
        if (history != null) history.recordOrUpdatePoll(roomId, poll);

        server.broadcastToRoom(roomId, ProtocolMessage.create(MessageType.POLL_UPDATE, roomId, userId, poll), null);
    }

    private void handlePollClose(ProtocolMessage msg) {
        if (roomId == null || participant == null || !participant.isHost()) return;
        Room room = roomManager.getRoom(roomId);
        if (room == null) return;

        JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
        if (obj == null || !obj.has("pollId")) return;

        PollData poll = room.getPoll(obj.get("pollId").getAsString());
        if (poll == null) return;

        poll.setClosed(true);
        MeetingHistoryStore history = getHistoryStore();
        if (history != null) history.recordOrUpdatePoll(roomId, poll);

        server.broadcastToRoom(roomId, ProtocolMessage.create(MessageType.POLL_UPDATE, roomId, userId, poll), null);
    }

    public synchronized void send(ProtocolMessage message) {
        if (!isRunning || out == null) return;
        try {
            String serialized = message.serialize();
            out.write(serialized);
            out.newLine();
            out.flush();
            server.recordTcpBytes(serialized.length() + 1L);
        } catch (IOException e) {
            LOGGER.fine("Không thể gửi dữ liệu TCP tới client " + userId + ": " + e.getMessage());
            cleanup();
        }
    }

    public void close() {
        isRunning = false;
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
    }

    private void cleanup() {
        isRunning = false;

        // Dọn dẹp nếu client ngắt kết nối khi đang đứng ở phòng chờ
        if (pendingRoomId != null && pendingId != null) {
            server.removeWaitingClient(pendingRoomId, pendingId);
            pendingRoomId = null;
            pendingId = null;
        }

        if (userId != null) {
            server.unregisterClient(userId);
        }
        if (roomId != null && userId != null) {
            Room room = roomManager.getRoom(roomId);
            if (room != null) {
                room.removeParticipant(userId);
                MeetingHistoryStore history = getHistoryStore();
                if (history != null) {
                    history.recordParticipantLeave(roomId, userId);
                }

                server.broadcastToRoom(roomId, ProtocolMessage.create(MessageType.USER_LEFT, roomId, userId, participant), null);
                logServer("INFO", "Người dùng [" + (participant != null ? participant.getDisplayName() : userId) + "] đã rời phòng: " + roomId);

                // Nếu phòng không còn ai và đang ghi âm -> tự dừng ghi âm để chốt file .wav
                if (room.getParticipantCount() == 0) {
                    ConferenceServer cs = server.getConferenceServer();
                    if (cs != null && cs.getUdpServer() != null && cs.getUdpServer().isRecording(roomId)) {
                        RoomAudioRecorder.RecordingResult res = cs.getUdpServer().stopRecording(roomId);
                        if (res != null && history != null) {
                            history.recordAudioRecording(roomId, res.fileName, res.fileSize, res.durationSeconds);
                        }
                    }
                    if (history != null) {
                        history.endMeeting(roomId);
                    }
                }
            }
        }
        close();
    }

    private MeetingHistoryStore getHistoryStore() {
        ConferenceServer cs = server.getConferenceServer();
        return cs != null ? cs.getHistoryStore() : null;
    }

    private void logServer(String level, String message) {
        ConferenceServer cs = server.getConferenceServer();
        if (cs != null) {
            cs.log(level, message);
        } else {
            LOGGER.info(message);
        }
    }

    public String getUserId() { return userId; }
    public String getRoomId() { return roomId; }
    public Participant getParticipant() { return participant; }
}
