package vn.vku.dacs4.server.tcp;

import vn.vku.dacs4.common.model.Participant;
import vn.vku.dacs4.common.model.Room;
import vn.vku.dacs4.common.protocol.MessageType;
import vn.vku.dacs4.common.protocol.ProtocolMessage;
import vn.vku.dacs4.server.core.ConferenceServer;
import vn.vku.dacs4.server.core.RoomManager;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Máy chủ TCP Socket điều khiển phiên họp (Signaling & Control Channel).
 * Hỗ trợ: Phòng chờ duyệt (Waiting Room), Bình chọn trực tiếp (Live Poll), Ghi âm cuộc họp, và đo băng thông TCP QoS.
 */
public class TcpSignalingServer {
    private static final Logger LOGGER = Logger.getLogger(TcpSignalingServer.class.getName());

    public static class WaitingEntry {
        public final String pendingId;
        public final String roomId;
        public final String displayName;
        public final String countryCode;
        public final int udpPort;
        public final long requestedAt;
        public final TcpClientHandler handler;

        public WaitingEntry(String pendingId, String roomId, String displayName, String countryCode, int udpPort, TcpClientHandler handler) {
            this.pendingId = pendingId;
            this.roomId = roomId;
            this.displayName = displayName;
            this.countryCode = countryCode;
            this.udpPort = udpPort;
            this.requestedAt = System.currentTimeMillis();
            this.handler = handler;
        }
    }

    private final int port;
    private final RoomManager roomManager;
    private final ConferenceServer conferenceServer;
    private ServerSocket serverSocket;
    private ExecutorService threadPool;
    private final Map<String, TcpClientHandler> activeClients = new ConcurrentHashMap<>();
    // Phòng chờ: Key = roomId, Value = Map<pendingId, WaitingEntry>
    private final Map<String, Map<String, WaitingEntry>> waitingRooms = new ConcurrentHashMap<>();
    private volatile boolean isRunning = false;

    // Đo băng thông TCP QoS
    private final AtomicLong totalTcpBytes = new AtomicLong(0);
    private volatile long lastCalcTime = System.currentTimeMillis();
    private volatile long lastBytesSnapshot = 0;
    private volatile double currentBytesPerSec = 0.0;

    public TcpSignalingServer(int port, RoomManager roomManager) {
        this(port, roomManager, null);
    }

    public TcpSignalingServer(int port, RoomManager roomManager, ConferenceServer conferenceServer) {
        this.port = port;
        this.roomManager = roomManager;
        this.conferenceServer = conferenceServer;
    }

    public ConferenceServer getConferenceServer() {
        return conferenceServer;
    }

    public synchronized void start() throws IOException {
        if (isRunning) return;

        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(port));

        threadPool = new ThreadPoolExecutor(
                10, 100, 60L, TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                new ThreadPoolExecutor.CallerRunsPolicy()
        );

        isRunning = true;
        LOGGER.info("TCP Signaling Server đang lắng nghe trên cổng: " + port);

        Thread listenThread = new Thread(this::listenLoop, "Tcp-Signaling-Accept");
        listenThread.setDaemon(true);
        listenThread.start();
    }

    public synchronized void stop() {
        isRunning = false;
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "Lỗi khi đóng TCP ServerSocket", e);
            }
        }

        for (TcpClientHandler handler : activeClients.values()) {
            handler.close();
        }
        activeClients.clear();

        for (Map<String, WaitingEntry> map : waitingRooms.values()) {
            for (WaitingEntry e : map.values()) {
                e.handler.close();
            }
        }
        waitingRooms.clear();

        if (threadPool != null && !threadPool.isShutdown()) {
            threadPool.shutdownNow();
        }
        LOGGER.info("TCP Signaling Server đã dừng hoạt động.");
    }

    private void listenLoop() {
        while (isRunning && !serverSocket.isClosed()) {
            try {
                Socket clientSocket = serverSocket.accept();
                clientSocket.setKeepAlive(true);
                clientSocket.setTcpNoDelay(true);

                TcpClientHandler handler = new TcpClientHandler(clientSocket, this, roomManager);
                threadPool.submit(handler);
            } catch (SocketException e) {
                if (!isRunning) break;
                LOGGER.warning("Ngoại lệ Socket TCP accept: " + e.getMessage());
            } catch (Exception e) {
                if (!isRunning) break;
                LOGGER.log(Level.WARNING, "Lỗi tiếp nhận kết nối TCP client", e);
            }
        }
    }

    public void registerClient(String userId, TcpClientHandler handler) {
        activeClients.put(userId, handler);
    }

    public void unregisterClient(String userId) {
        activeClients.remove(userId);
    }

    public void sendToUser(String userId, ProtocolMessage message) {
        TcpClientHandler handler = activeClients.get(userId);
        if (handler != null) {
            handler.send(message);
        }
    }

    public void broadcastToRoom(String roomId, ProtocolMessage message, String excludeUserId) {
        Room room = roomManager.getRoom(roomId);
        if (room == null) return;

        for (Participant p : room.getParticipantList()) {
            if (excludeUserId != null && excludeUserId.equals(p.getUserId())) {
                continue;
            }
            sendToUser(p.getUserId(), message);
        }
    }

    public void sendToRoomHosts(String roomId, ProtocolMessage message) {
        Room room = roomManager.getRoom(roomId);
        if (room == null) return;
        for (Participant p : room.getParticipantList()) {
            if (p.isHost()) {
                sendToUser(p.getUserId(), message);
            }
        }
    }

    // --- PHÒNG CHỜ DUYỆT (WAITING ROOM) ---
    public void addWaitingClient(WaitingEntry entry) {
        waitingRooms.computeIfAbsent(entry.roomId, k -> new ConcurrentHashMap<>())
                .put(entry.pendingId, entry);
        notifyHostsWaitingList(entry.roomId);
    }

    public WaitingEntry removeWaitingClient(String roomId, String pendingId) {
        if (roomId == null || pendingId == null) return null;
        Map<String, WaitingEntry> map = waitingRooms.get(roomId);
        if (map == null) return null;
        WaitingEntry removed = map.remove(pendingId);
        if (removed != null) {
            notifyHostsWaitingList(roomId);
        }
        return removed;
    }

    public List<Map<String, Object>> getWaitingListSnapshot(String roomId) {
        List<Map<String, Object>> list = new ArrayList<>();
        Map<String, WaitingEntry> map = waitingRooms.get(roomId);
        if (map != null) {
            for (WaitingEntry e : map.values()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("pendingId", e.pendingId);
                item.put("displayName", e.displayName);
                item.put("countryCode", e.countryCode);
                item.put("requestedAt", e.requestedAt);
                list.add(item);
            }
        }
        return list;
    }

    public void notifyHostsWaitingList(String roomId) {
        Room room = roomManager.getRoom(roomId);
        if (room == null) return;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("waitingRoomEnabled", room.isWaitingRoomEnabled());
        payload.put("waitingUsers", getWaitingListSnapshot(roomId));
        sendToRoomHosts(roomId, ProtocolMessage.create(MessageType.WAITING_ROOM_UPDATE, roomId, "SYSTEM", payload));
    }

    public void kickUser(String userId, String reason) {
        TcpClientHandler handler = activeClients.get(userId);
        if (handler != null) {
            handler.send(ProtocolMessage.create(MessageType.KICKED, handler.getRoomId(), userId, reason));
            handler.close();
        }
    }

    public void recordTcpBytes(long bytes) {
        if (bytes > 0) {
            totalTcpBytes.addAndGet(bytes);
        }
    }

    public double getBytesPerSecond() {
        long now = System.currentTimeMillis();
        long elapsed = now - lastCalcTime;
        if (elapsed >= 1000) {
            long curr = totalTcpBytes.get();
            currentBytesPerSec = ((double) (curr - lastBytesSnapshot) * 1000.0) / elapsed;
            lastBytesSnapshot = curr;
            lastCalcTime = now;
        }
        return currentBytesPerSec;
    }

    public int getConnectedClientsCount() {
        return activeClients.size();
    }
}
