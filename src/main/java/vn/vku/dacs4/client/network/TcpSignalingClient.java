package vn.vku.dacs4.client.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import vn.vku.dacs4.common.model.ChatMessage;
import vn.vku.dacs4.common.model.Participant;
import vn.vku.dacs4.common.model.PollData;
import vn.vku.dacs4.common.protocol.JsonUtils;
import vn.vku.dacs4.common.protocol.MessageType;
import vn.vku.dacs4.common.protocol.ProtocolMessage;

import java.io.*;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Quản lý kết nối TCP chuyên biệt giữa Client và Máy chủ báo hiệu (Signaling).
 * Hỗ trợ: Phòng chờ duyệt, Bình chọn trực tiếp (Live Poll), Ghi âm Server, Chia sẻ tệp SHA-256 và đo băng thông TCP QoS.
 */
public class TcpSignalingClient {
    private static final Logger LOGGER = Logger.getLogger(TcpSignalingClient.class.getName());

    public static class WaitingUser {
        public final String pendingId;
        public final String displayName;
        public final String countryCode;
        public final long requestedAt;

        public WaitingUser(String pendingId, String displayName, String countryCode, long requestedAt) {
            this.pendingId = pendingId;
            this.displayName = displayName;
            this.countryCode = countryCode;
            this.requestedAt = requestedAt;
        }
    }

    public interface SignalingListener {
        void onJoinSuccess(String userId, boolean isHost, String roomName, List<Participant> participants);
        void onJoinRejected(String reason);
        void onUserJoined(Participant participant);
        void onUserLeft(Participant participant);
        void onChatMessage(ChatMessage message);
        void onStateChange(Participant participant);
        void onFileShared(String fileName, long fileSize, String downloadUrl, String uploader);
        void onScreenFrameReceived(String base64Jpeg);
        void onPingUpdated(long rttMs);
        void onKicked(String reason);
        void onDisconnected(String reason);

        // Các callback mở rộng (default để giữ tương thích ngược)
        default void onFileSharedEx(String fileId, String fileName, long fileSize, String downloadUrl, String uploader, String sha256) {
            onFileShared(fileName, fileSize, downloadUrl, uploader);
        }
        default void onWaitingRoomStatus(String roomName, String message) {}
        default void onWaitingRoomUpdate(boolean enabled, List<WaitingUser> waitingUsers) {}
        default void onPollUpdated(PollData poll) {}
        default void onRecordingStateChanged(boolean isRecording, String message, String fileName) {}
        default void onVideoFrameReceived(String senderUserId, String base64Jpeg) {}
    }

    private final String serverHost;
    private final int serverTcpPort;
    private final List<SignalingListener> listeners = new CopyOnWriteArrayList<>();

    private Socket socket;
    private BufferedReader in;
    private BufferedWriter out;
    private Thread receiveThread;
    private volatile boolean isRunning = false;

    private String userId;
    private String roomId;
    private boolean initialWaitingRoomEnabled = false;
    private boolean initialRecordingState = false;

    // Đo băng thông TCP QoS
    private final AtomicLong totalBytesTransferred = new AtomicLong(0);
    private volatile long lastCalcTime = System.currentTimeMillis();
    private volatile long lastBytesSnapshot = 0;
    private volatile double currentKBps = 0.0;

    public TcpSignalingClient(String serverHost, int serverTcpPort) {
        this.serverHost = serverHost;
        this.serverTcpPort = serverTcpPort;
    }

    public void addListener(SignalingListener listener) {
        listeners.add(listener);
    }

    public void removeListener(SignalingListener listener) {
        listeners.remove(listener);
    }

    public synchronized void connectAndJoin(String roomId, String token, String displayName, int udpPort, String countryCode) throws IOException {
        this.roomId = roomId;

        socket = new Socket(serverHost, serverTcpPort);
        socket.setKeepAlive(true);
        socket.setTcpNoDelay(true);

        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

        isRunning = true;
        receiveThread = new Thread(this::receiveLoop, "Tcp-Client-Receive");
        receiveThread.setDaemon(true);
        receiveThread.start();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("token", token);
        payload.put("displayName", displayName);
        payload.put("udpPort", udpPort);
        payload.put("countryCode", countryCode);

        send(ProtocolMessage.create(MessageType.JOIN_REQUEST, roomId, null, payload));
    }

    private void receiveLoop() {
        try {
            String line;
            while (isRunning && (line = in.readLine()) != null) {
                if (line.isBlank()) continue;
                totalBytesTransferred.addAndGet(line.length() + 1L);
                ProtocolMessage msg = ProtocolMessage.deserialize(line);
                if (msg != null) {
                    handleMessage(msg);
                }
            }
        } catch (SocketException e) {
            LOGGER.fine("Socket đóng kết nối.");
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Mất kết nối TCP với máy chủ", e);
        } finally {
            if (isRunning) {
                disconnect("Mất kết nối tới máy chủ hội thảo.");
            }
        }
    }

    private void handleMessage(ProtocolMessage msg) {
        MessageType type = msg.getType();
        if (type == null) return;

        switch (type) {
            case WAITING_ROOM_STATUS -> {
                JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
                if (obj != null) {
                    String roomName = obj.has("roomName") ? obj.get("roomName").getAsString() : roomId;
                    String message = obj.has("message") ? obj.get("message").getAsString() : "Đang đợi Chủ tọa duyệt...";
                    for (SignalingListener l : listeners) {
                        l.onWaitingRoomStatus(roomName, message);
                    }
                }
            }
            case WAITING_ROOM_UPDATE -> {
                JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
                if (obj != null) {
                    boolean enabled = obj.has("waitingRoomEnabled") && obj.get("waitingRoomEnabled").getAsBoolean();
                    List<WaitingUser> list = new ArrayList<>();
                    if (obj.has("waitingUsers") && obj.get("waitingUsers").isJsonArray()) {
                        for (JsonElement el : obj.getAsJsonArray("waitingUsers")) {
                            JsonObject u = el.getAsJsonObject();
                            list.add(new WaitingUser(
                                    u.get("pendingId").getAsString(),
                                    u.get("displayName").getAsString(),
                                    u.has("countryCode") ? u.get("countryCode").getAsString() : "VN",
                                    u.has("requestedAt") ? u.get("requestedAt").getAsLong() : 0
                            ));
                        }
                    }
                    for (SignalingListener l : listeners) {
                        l.onWaitingRoomUpdate(enabled, list);
                    }
                }
            }
            case JOIN_SUCCESS -> {
                JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
                if (obj != null) {
                    this.userId = obj.get("userId").getAsString();
                    boolean isHost = obj.get("isHost").getAsBoolean();
                    String roomName = obj.get("roomName").getAsString();
                    this.initialWaitingRoomEnabled = obj.has("waitingRoomEnabled") && obj.get("waitingRoomEnabled").getAsBoolean();
                    this.initialRecordingState = obj.has("isRecording") && obj.get("isRecording").getAsBoolean();

                    List<Participant> list = new ArrayList<>();
                    if (obj.has("participants")) {
                        JsonArray arr = obj.getAsJsonArray("participants");
                        for (JsonElement el : arr) {
                            Participant p = JsonUtils.fromJson(el.toString(), Participant.class);
                            if (p != null) list.add(p);
                        }
                    }
                    for (SignalingListener l : listeners) {
                        l.onJoinSuccess(userId, isHost, roomName, list);
                    }
                }
            }
            case JOIN_REJECTED -> {
                String reason = msg.getPayload();
                for (SignalingListener l : listeners) {
                    l.onJoinRejected(reason);
                }
                disconnect(reason);
            }
            case USER_JOINED -> {
                Participant p = JsonUtils.fromJson(msg.getPayload(), Participant.class);
                if (p != null) {
                    for (SignalingListener l : listeners) l.onUserJoined(p);
                }
            }
            case USER_LEFT -> {
                Participant p = JsonUtils.fromJson(msg.getPayload(), Participant.class);
                if (p != null) {
                    for (SignalingListener l : listeners) l.onUserLeft(p);
                }
            }
            case CHAT_MESSAGE -> {
                ChatMessage chat = JsonUtils.fromJson(msg.getPayload(), ChatMessage.class);
                if (chat != null) {
                    for (SignalingListener l : listeners) l.onChatMessage(chat);
                }
            }
            case FILE_SHARED -> {
                JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
                if (obj != null) {
                    String fileId = obj.has("fileId") ? obj.get("fileId").getAsString() : "";
                    String fileName = obj.get("fileName").getAsString();
                    long fileSize = obj.get("fileSize").getAsLong();
                    String downloadUrl = obj.get("downloadUrl").getAsString();
                    String uploader = obj.has("uploader") ? obj.get("uploader").getAsString() : "Thành viên";
                    String sha256 = obj.has("sha256") ? obj.get("sha256").getAsString() : "";
                    for (SignalingListener l : listeners) {
                        l.onFileSharedEx(fileId, fileName, fileSize, downloadUrl, uploader, sha256);
                    }
                }
            }
            case SCREEN_FRAME -> {
                String base64 = msg.getPayload();
                for (SignalingListener l : listeners) l.onScreenFrameReceived(base64);
            }
            case VIDEO_FRAME -> {
                String senderId = msg.getSenderId();
                String base64 = msg.getPayload();
                if (senderId != null && base64 != null) {
                    for (SignalingListener l : listeners) l.onVideoFrameReceived(senderId, base64);
                }
            }
            case STATE_CHANGE -> {
                Participant p = JsonUtils.fromJson(msg.getPayload(), Participant.class);
                if (p != null) {
                    for (SignalingListener l : listeners) l.onStateChange(p);
                }
            }
            case POLL_UPDATE -> {
                PollData poll = JsonUtils.fromJson(msg.getPayload(), PollData.class);
                if (poll != null) {
                    for (SignalingListener l : listeners) l.onPollUpdated(poll);
                }
            }
            case RECORDING_STATE -> {
                JsonObject obj = JsonUtils.fromJson(msg.getPayload(), JsonObject.class);
                if (obj != null) {
                    boolean rec = obj.has("isRecording") && obj.get("isRecording").getAsBoolean();
                    String message = obj.has("message") ? obj.get("message").getAsString() : "";
                    String fileName = obj.has("fileName") ? obj.get("fileName").getAsString() : "";
                    for (SignalingListener l : listeners) l.onRecordingStateChanged(rec, message, fileName);
                }
            }
            case PONG -> {
                try {
                    long sentTime = Long.parseLong(msg.getPayload().trim());
                    long rtt = Math.max(1, System.currentTimeMillis() - sentTime);
                    for (SignalingListener l : listeners) l.onPingUpdated(rtt);
                } catch (Exception ignored) {}
            }
            case KICKED -> {
                String reason = msg.getPayload();
                for (SignalingListener l : listeners) l.onKicked(reason);
                disconnect(reason);
            }
            default -> {}
        }
    }

    public synchronized void send(ProtocolMessage msg) {
        if (!isRunning || out == null) return;
        try {
            String serialized = msg.serialize();
            out.write(serialized);
            out.newLine();
            out.flush();
            totalBytesTransferred.addAndGet(serialized.length() + 1L);
        } catch (IOException e) {
            LOGGER.warning("Lỗi gửi dữ liệu TCP: " + e.getMessage());
        }
    }

    public void sendChatMessage(String content) {
        if (userId == null || roomId == null) return;
        ChatMessage chat = new ChatMessage(roomId, userId, "", content);
        send(ProtocolMessage.create(MessageType.CHAT_MESSAGE, roomId, userId, chat));
    }

    public void sendStateChange(boolean isMicMuted, boolean isCamMuted) {
        if (userId == null || roomId == null) return;
        Map<String, Object> state = Map.of("isMicMuted", isMicMuted, "isCamMuted", isCamMuted);
        send(ProtocolMessage.create(MessageType.STATE_CHANGE, roomId, userId, state));
    }

    public void sendScreenFrame(String base64Jpeg) {
        if (userId == null || roomId == null) return;
        send(new ProtocolMessage(MessageType.SCREEN_FRAME, roomId, userId, base64Jpeg));
    }

    public void sendVideoFrame(String base64Jpeg) {
        if (userId == null || roomId == null) return;
        send(new ProtocolMessage(MessageType.VIDEO_FRAME, roomId, userId, base64Jpeg));
    }

    public void sendPing() {
        if (!isRunning || userId == null) return;
        send(new ProtocolMessage(MessageType.PING, roomId, userId, String.valueOf(System.currentTimeMillis())));
    }

    public void sendHostMuteAll() {
        if (userId == null || roomId == null) return;
        send(ProtocolMessage.create(MessageType.HOST_COMMAND, roomId, userId, Map.of("action", "MUTE_ALL")));
    }

    public void sendHostKick(String targetUserId) {
        if (userId == null || roomId == null) return;
        send(ProtocolMessage.create(MessageType.HOST_COMMAND, roomId, userId, Map.of("action", "KICK", "targetUserId", targetUserId)));
    }

    public void sendToggleWaitingRoom(boolean enabled) {
        if (userId == null || roomId == null) return;
        send(ProtocolMessage.create(MessageType.HOST_COMMAND, roomId, userId, Map.of("action", "TOGGLE_WAITING_ROOM", "enabled", enabled)));
    }

    public void sendApproveWaitingUser(String pendingId) {
        if (userId == null || roomId == null) return;
        send(ProtocolMessage.create(MessageType.HOST_COMMAND, roomId, userId, Map.of("action", "APPROVE_USER", "pendingId", pendingId)));
    }

    public void sendDenyWaitingUser(String pendingId) {
        if (userId == null || roomId == null) return;
        send(ProtocolMessage.create(MessageType.HOST_COMMAND, roomId, userId, Map.of("action", "DENY_USER", "pendingId", pendingId)));
    }

    public void sendStartRecording() {
        if (userId == null || roomId == null) return;
        send(ProtocolMessage.create(MessageType.HOST_COMMAND, roomId, userId, Map.of("action", "START_RECORDING")));
    }

    public void sendStopRecording() {
        if (userId == null || roomId == null) return;
        send(ProtocolMessage.create(MessageType.HOST_COMMAND, roomId, userId, Map.of("action", "STOP_RECORDING")));
    }

    public void sendPollCreate(String question, List<String> options) {
        if (userId == null || roomId == null) return;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("question", question);
        payload.put("options", options);
        send(ProtocolMessage.create(MessageType.POLL_CREATE, roomId, userId, payload));
    }

    public void sendPollVote(String pollId, int optionIndex) {
        if (userId == null || roomId == null) return;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("pollId", pollId);
        payload.put("optionIndex", optionIndex);
        send(ProtocolMessage.create(MessageType.POLL_VOTE, roomId, userId, payload));
    }

    public void sendPollClose(String pollId) {
        if (userId == null || roomId == null) return;
        send(ProtocolMessage.create(MessageType.POLL_CLOSE, roomId, userId, Map.of("pollId", pollId)));
    }

    public double getBandwidthKBps() {
        long now = System.currentTimeMillis();
        long elapsed = now - lastCalcTime;
        if (elapsed >= 1000) {
            long curr = totalBytesTransferred.get();
            currentKBps = (((double) (curr - lastBytesSnapshot) * 1000.0) / elapsed) / 1024.0;
            lastBytesSnapshot = curr;
            lastCalcTime = now;
        }
        return currentKBps;
    }

    public synchronized void disconnect(String reason) {
        if (!isRunning) return;
        isRunning = false;

        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {}

        for (SignalingListener l : listeners) {
            try {
                l.onDisconnected(reason);
            } catch (Exception ignored) {}
        }
    }

    public String getUserId() { return userId; }
    public boolean isInitialWaitingRoomEnabled() { return initialWaitingRoomEnabled; }
    public boolean isInitialRecordingState() { return initialRecordingState; }
}
