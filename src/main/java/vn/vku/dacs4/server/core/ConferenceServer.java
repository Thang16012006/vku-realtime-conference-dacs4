package vn.vku.dacs4.server.core;

import vn.vku.dacs4.common.Config;
import vn.vku.dacs4.server.http.SimpleHttpServer;
import vn.vku.dacs4.server.tcp.TcpSignalingServer;
import vn.vku.dacs4.server.udp.LanDiscoveryServer;
import vn.vku.dacs4.server.udp.RoomAudioRecorder;
import vn.vku.dacs4.server.udp.UdpMediaServer;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.BindException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Lớp điều phối trung tâm toàn bộ máy chủ hội thảo trực tuyến VKU (ConferenceServer).
 * Quản lý vòng đời cả 4 phân hệ mạng (Web HTTP, TCP Signaling, UDP Audio Media, UDP LAN Discovery)
 * cùng Kho lưu trữ lịch sử cuộc họp bền vững (MeetingHistoryStore).
 */
public class ConferenceServer {
    private static final Logger LOGGER = Logger.getLogger(ConferenceServer.class.getName());

    private final int httpPort;
    private final int tcpPort;
    private final int udpPort;
    private final int discoveryPort;
    private final String webRoot;

    private final RoomManager roomManager;
    private final MeetingHistoryStore historyStore;
    private final UserDatabaseManager userDatabaseManager;
    private SimpleHttpServer httpServer;
    private TcpSignalingServer tcpServer;
    private UdpMediaServer udpServer;
    private LanDiscoveryServer discoveryServer;

    private volatile boolean isRunning = false;
    private long startTime = 0;

    private PrintWriter logFileWriter;
    private final Object logFileLock = new Object();

    public interface ServerLogListener {
        void onLog(String level, String message);
    }
    private final CopyOnWriteArrayList<ServerLogListener> logListeners = new CopyOnWriteArrayList<>();

    public ConferenceServer() {
        this(Config.getHttpPort(), Config.getTcpPort(), Config.getUdpPort(), Config.getDiscoveryPort(), Config.getWebRoot());
    }

    public ConferenceServer(int httpPort, int tcpPort, int udpPort, String webRoot) {
        this(httpPort, tcpPort, udpPort, Config.getDiscoveryPort(), webRoot);
    }

    public ConferenceServer(int httpPort, int tcpPort, int udpPort, int discoveryPort, String webRoot) {
        this.httpPort = httpPort;
        this.tcpPort = tcpPort;
        this.udpPort = udpPort;
        this.discoveryPort = discoveryPort;
        this.webRoot = webRoot;
        this.roomManager = new RoomManager();
        this.historyStore = new MeetingHistoryStore();
        this.userDatabaseManager = new UserDatabaseManager();
        initLogFile();
    }

    private void initLogFile() {
        try {
            File logFile = new File("server.log");
            logFileWriter = new PrintWriter(new FileWriter(logFile, true), true);
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Không thể khởi tạo tệp ghi nhật ký server.log", e);
        }
    }

    public synchronized void start() throws Exception {
        if (isRunning) return;

        log("INFO", "Đang khởi động hệ thống máy chủ hội thảo trực tuyến VKU...");

        try {
            // 1. Khởi chạy HTTP Server
            httpServer = new SimpleHttpServer(httpPort, webRoot, roomManager, this);
            httpServer.start();
            log("INFO", "Cổng Web HTTP [" + httpPort + "] đã sẵn sàng.");

            // 2. Khởi chạy TCP Signaling Server
            tcpServer = new TcpSignalingServer(tcpPort, roomManager, this);
            tcpServer.start();
            log("INFO", "Cổng TCP Báo hiệu [" + tcpPort + "] đã sẵn sàng.");

            // 3. Khởi chạy UDP Media Server
            udpServer = new UdpMediaServer(udpPort, roomManager);
            udpServer.start();
            log("INFO", "Cổng UDP Âm thanh [" + udpPort + "] đã sẵn sàng.");

            // 4. Khởi chạy UDP LAN Discovery Server (không làm hỏng khởi động nếu cổng bận)
            try {
                discoveryServer = new LanDiscoveryServer(discoveryPort, roomManager, this);
                discoveryServer.start();
                log("INFO", "Cổng UDP Quét LAN [" + discoveryPort + "] đã sẵn sàng.");
            } catch (Exception de) {
                log("WARN", "Không thể mở cổng UDP LAN Discovery [" + discoveryPort + "]: " + de.getMessage());
            }

            this.startTime = System.currentTimeMillis();
            this.isRunning = true;
            log("INFO", "CSDL SQLite [" + userDatabaseManager.getDbPath().getFileName() + "] sẵn sàng (" + userDatabaseManager.getUserCount() + " tài khoản đã đăng ký).");
            log("INFO", ">>> HỆ THỐNG MÁY CHỦ ĐÃ HOẠT ĐỘNG HOÀN TOÀN (HTTP + TCP + UDP + LAN DISCOVERY + SQLITE) <<<");
        } catch (BindException e) {
            log("ERROR", "LỖI TRÙNG CỔNG MẠNG: Một trong các cổng (" + httpPort + ", " + tcpPort + ", " + udpPort + ") đang bị ứng dụng khác chiếm giữ!");
            stop();
            throw new Exception("Lỗi cổng mạng đang bận (BindException): " + e.getMessage(), e);
        } catch (Exception e) {
            log("ERROR", "Lỗi khởi động máy chủ: " + e.getMessage());
            stop();
            throw e;
        }
    }

    public synchronized void stop() {
        if (!isRunning && httpServer == null && tcpServer == null && udpServer == null && discoveryServer == null) return;

        log("INFO", "Đang tắt các dịch vụ máy chủ...");

        // Dừng ghi âm đang chạy và lưu vào lịch sử trước khi tắt
        if (udpServer != null) {
            Map<String, RoomAudioRecorder.RecordingResult> saved = udpServer.stopAllRecordings();
            for (Map.Entry<String, RoomAudioRecorder.RecordingResult> entry : saved.entrySet()) {
                RoomAudioRecorder.RecordingResult r = entry.getValue();
                historyStore.recordAudioRecording(entry.getKey(), r.fileName, r.fileSize, r.durationSeconds);
            }
        }
        historyStore.endAllActiveMeetings();

        if (discoveryServer != null) {
            try { discoveryServer.stop(); } catch (Exception ignored) {}
            discoveryServer = null;
        }
        if (httpServer != null) {
            try { httpServer.stop(); } catch (Exception ignored) {}
            httpServer = null;
        }
        if (tcpServer != null) {
            try { tcpServer.stop(); } catch (Exception ignored) {}
            tcpServer = null;
        }
        if (udpServer != null) {
            try { udpServer.stop(); } catch (Exception ignored) {}
            udpServer = null;
        }

        this.isRunning = false;
        log("INFO", "Toàn bộ hệ thống máy chủ đã dừng an toàn (Graceful Shutdown).");

        synchronized (logFileLock) {
            if (logFileWriter != null) {
                logFileWriter.flush();
            }
        }
    }

    public void addLogListener(ServerLogListener listener) {
        logListeners.add(listener);
    }

    public void removeLogListener(ServerLogListener listener) {
        logListeners.remove(listener);
    }

    public void log(String level, String message) {
        String timeStr = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").format(new Date());
        String logLine = String.format("[%s] [%-5s] %s", timeStr, level, message);

        LOGGER.log("ERROR".equals(level) ? Level.SEVERE : Level.INFO, message);

        synchronized (logFileLock) {
            if (logFileWriter != null) {
                logFileWriter.println(logLine);
            }
        }

        for (ServerLogListener l : logListeners) {
            try {
                l.onLog(level, message);
            } catch (Exception ignored) {}
        }
    }

    public boolean isRunning() { return isRunning; }
    public int getHttpPort() { return httpPort; }
    public int getTcpPort() { return tcpPort; }
    public int getUdpPort() { return udpPort; }
    public int getDiscoveryPort() { return discoveryPort; }
    public RoomManager getRoomManager() { return roomManager; }
    public MeetingHistoryStore getHistoryStore() { return historyStore; }
    public UserDatabaseManager getUserDatabaseManager() { return userDatabaseManager; }
    public TcpSignalingServer getTcpServer() { return tcpServer; }
    public UdpMediaServer getUdpServer() { return udpServer; }

    public long getUptimeSeconds() {
        if (!isRunning) return 0;
        return (System.currentTimeMillis() - startTime) / 1000;
    }

    public long getUdpRelayedCount() {
        return udpServer != null ? udpServer.getTotalRelayed() : 0;
    }

    public long getUdpDroppedCount() {
        return udpServer != null ? udpServer.getTotalDropped() : 0;
    }

    public double getUdpPacketRate() {
        return udpServer != null ? udpServer.getPacketRatePerSecond() : 0.0;
    }

    public double getUdpBytesPerSec() {
        return udpServer != null ? udpServer.getBytesPerSecond() : 0.0;
    }

    public double getTcpBytesPerSec() {
        return tcpServer != null ? tcpServer.getBytesPerSecond() : 0.0;
    }

    public int getConnectedClientsCount() {
        return tcpServer != null ? tcpServer.getConnectedClientsCount() : 0;
    }
}
