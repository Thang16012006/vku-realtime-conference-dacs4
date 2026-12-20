package vn.vku.dacs4.server.udp;

import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.model.AudioPacket;
import vn.vku.dacs4.common.model.Participant;
import vn.vku.dacs4.common.model.Room;
import vn.vku.dacs4.server.core.RoomManager;

import java.io.IOException;
import java.net.*;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Máy chủ chuyển tiếp âm thanh đa phương tiện thời gian thực qua Socket UDP (Audio Media Relay Server).
 * Tích hợp: Thống kê băng thông QoS (pkt/s, KB/s) và Bộ trộn ghi âm cuộc họp phía Server (RoomAudioRecorder -> .wav).
 */
public class UdpMediaServer {
    private static final Logger LOGGER = Logger.getLogger(UdpMediaServer.class.getName());

    private final int port;
    private final RoomManager roomManager;
    private final Path recordingsDir = Paths.get("recordings").toAbsolutePath().normalize();
    private final Map<String, RoomAudioRecorder> activeRecorders = new ConcurrentHashMap<>();

    private DatagramSocket socket;
    private ExecutorService relayWorkers;
    private volatile boolean isRunning = false;

    // Thống kê hiệu năng gói tin & băng thông QoS
    private final AtomicLong totalReceived = new AtomicLong(0);
    private final AtomicLong totalRelayed = new AtomicLong(0);
    private final AtomicLong totalDropped = new AtomicLong(0);
    private final AtomicLong totalBytesTransferred = new AtomicLong(0);

    private volatile long lastCalculatedTime = System.currentTimeMillis();
    private volatile long lastRelayedSnapshot = 0;
    private volatile long lastBytesSnapshot = 0;
    private volatile double currentPacketRate = 0.0;
    private volatile double currentBytesPerSec = 0.0;

    public UdpMediaServer(int port, RoomManager roomManager) {
        this.port = port;
        this.roomManager = roomManager;
    }

    public synchronized void start() throws SocketException {
        if (isRunning) return;

        socket = new DatagramSocket(new InetSocketAddress(port));
        socket.setReceiveBufferSize(512 * 1024);
        socket.setSendBufferSize(512 * 1024);

        relayWorkers = new ThreadPoolExecutor(
                4, 16, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(500),
                new ThreadPoolExecutor.DiscardPolicy()
        );

        isRunning = true;
        LOGGER.info("UDP Media Server đang lắng nghe trên cổng: " + port);

        Thread receiveThread = new Thread(this::receiveLoop, "Udp-Media-Receive");
        receiveThread.setDaemon(true);
        receiveThread.start();
    }

    public synchronized void stop() {
        isRunning = false;
        stopAllRecordings();
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
        if (relayWorkers != null && !relayWorkers.isShutdown()) {
            relayWorkers.shutdownNow();
        }
        LOGGER.info("UDP Media Server đã dừng hoạt động.");
    }

    public boolean startRecording(String roomId) {
        if (roomId == null) return false;
        RoomAudioRecorder existing = activeRecorders.get(roomId);
        if (existing != null && existing.isRecording()) return true;

        RoomAudioRecorder recorder = new RoomAudioRecorder(roomId, recordingsDir);
        if (recorder.start()) {
            activeRecorders.put(roomId, recorder);
            Room room = roomManager.getRoom(roomId);
            if (room != null) room.setRecording(true);
            return true;
        }
        return false;
    }

    public RoomAudioRecorder.RecordingResult stopRecording(String roomId) {
        if (roomId == null) return null;
        RoomAudioRecorder recorder = activeRecorders.remove(roomId);
        Room room = roomManager.getRoom(roomId);
        if (room != null) room.setRecording(false);
        if (recorder != null) {
            return recorder.stop();
        }
        return null;
    }

    public boolean isRecording(String roomId) {
        RoomAudioRecorder rec = roomId != null ? activeRecorders.get(roomId) : null;
        return rec != null && rec.isRecording();
    }

    public Map<String, RoomAudioRecorder.RecordingResult> stopAllRecordings() {
        Map<String, RoomAudioRecorder.RecordingResult> results = new ConcurrentHashMap<>();
        for (String roomId : activeRecorders.keySet()) {
            RoomAudioRecorder.RecordingResult r = stopRecording(roomId);
            if (r != null) results.put(roomId, r);
        }
        return results;
    }

    public Path getRecordingsDir() {
        return recordingsDir;
    }

    private void receiveLoop() {
        byte[] buffer = new byte[Constants.UDP_MAX_PACKET_SIZE];

        while (isRunning && !socket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                totalReceived.incrementAndGet();
                totalBytesTransferred.addAndGet(packet.getLength());

                byte[] packetData = new byte[packet.getLength()];
                System.arraycopy(packet.getData(), 0, packetData, 0, packet.getLength());

                relayWorkers.submit(() -> processAndRelay(packetData, packetData.length));
            } catch (SocketException e) {
                if (!isRunning) break;
                LOGGER.warning("Ngoại lệ Socket UDP: " + e.getMessage());
            } catch (Exception e) {
                if (!isRunning) break;
                LOGGER.log(Level.WARNING, "Lỗi tiếp nhận gói tin UDP", e);
            }
        }
    }

    private void processAndRelay(byte[] data, int length) {
        AudioPacket audioPacket = AudioPacket.fromBytes(data, length);
        if (audioPacket == null) {
            totalDropped.incrementAndGet();
            return;
        }

        String roomId = audioPacket.getRoomId();
        Room room = roomManager.getRoom(roomId);
        if (room == null) {
            totalDropped.incrementAndGet();
            return;
        }

        // Nếu phòng đang ghi âm cuộc họp, nạp luồng PCM vào Audio Mixer
        RoomAudioRecorder recorder = activeRecorders.get(roomId);
        if (recorder != null && recorder.isRecording()) {
            recorder.feedAudio(audioPacket.getSenderId(), audioPacket.getAudioData());
        }

        String senderId = audioPacket.getSenderId();
        for (Participant participant : room.getParticipantList()) {
            if (participant.getUserId().equals(senderId) || participant.getUdpPort() <= 0) {
                continue;
            }

            try {
                InetAddress targetAddr = InetAddress.getByName(participant.getClientIp());
                DatagramPacket outPacket = new DatagramPacket(data, length, targetAddr, participant.getUdpPort());
                socket.send(outPacket);
                totalRelayed.incrementAndGet();
                totalBytesTransferred.addAndGet(length);
            } catch (IOException e) {
                totalDropped.incrementAndGet();
                LOGGER.fine("Không thể gửi UDP tới " + participant.getDisplayName() + ": " + e.getMessage());
            }
        }
    }

    private void refreshRatesIfNeeded() {
        long now = System.currentTimeMillis();
        long elapsed = now - lastCalculatedTime;
        if (elapsed >= 1000) {
            long currentRelayed = totalRelayed.get();
            long currentBytes = totalBytesTransferred.get();
            currentPacketRate = ((double) (currentRelayed - lastRelayedSnapshot) * 1000.0) / elapsed;
            currentBytesPerSec = ((double) (currentBytes - lastBytesSnapshot) * 1000.0) / elapsed;
            lastRelayedSnapshot = currentRelayed;
            lastBytesSnapshot = currentBytes;
            lastCalculatedTime = now;
        }
    }

    public long getTotalRelayed() {
        return totalRelayed.get();
    }

    public long getTotalDropped() {
        return totalDropped.get();
    }

    public double getPacketRatePerSecond() {
        refreshRatesIfNeeded();
        return currentPacketRate;
    }

    public double getBytesPerSecond() {
        refreshRatesIfNeeded();
        return currentBytesPerSec;
    }
}
