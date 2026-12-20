package vn.vku.dacs4.client.network;

import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.model.AudioPacket;

import java.io.IOException;
import java.net.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Quản lý truyền nhận luồng âm thanh thoại qua Socket UDP tại máy Client.
 * Tích hợp đo băng thông UDP gửi/nhận thời gian thực (KB/s) phục vụ QoS Monitor.
 */
public class UdpMediaClient {
    private static final Logger LOGGER = Logger.getLogger(UdpMediaClient.class.getName());

    private final String serverHost;
    private final int serverUdpPort;
    private final Consumer<AudioPacket> packetConsumer;

    private DatagramSocket socket;
    private InetAddress serverAddress;
    private Thread receiveThread;
    private final AtomicBoolean isRunning = new AtomicBoolean(false);

    // Thống kê băng thông QoS
    private final AtomicLong totalBytesTransferred = new AtomicLong(0);
    private volatile long lastCalcTime = System.currentTimeMillis();
    private volatile long lastBytesSnapshot = 0;
    private volatile double currentKBps = 0.0;

    public UdpMediaClient(String serverHost, int serverUdpPort, Consumer<AudioPacket> packetConsumer) {
        this.serverHost = serverHost;
        this.serverUdpPort = serverUdpPort;
        this.packetConsumer = packetConsumer;
    }

    public synchronized boolean start() {
        if (isRunning.get()) return true;

        try {
            serverAddress = InetAddress.getByName(serverHost);
            socket = new DatagramSocket(0);
            socket.setReceiveBufferSize(256 * 1024);
            socket.setSendBufferSize(256 * 1024);

            isRunning.set(true);
            receiveThread = new Thread(this::receiveLoop, "Udp-Client-Receive");
            receiveThread.setDaemon(true);
            receiveThread.start();

            LOGGER.info("UDP Media Client đã mở cổng cục bộ: " + socket.getLocalPort());
            return true;
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Không thể khởi động UDP Media Client", e);
            return false;
        }
    }

    public synchronized void stop() {
        isRunning.set(false);
        if (socket != null && !socket.isClosed()) {
            socket.close();
            socket = null;
        }
        if (receiveThread != null) {
            try {
                receiveThread.join(300);
            } catch (InterruptedException ignored) {}
            receiveThread = null;
        }
        LOGGER.info("UDP Media Client đã dừng.");
    }

    public synchronized void sendAudioChunk(String roomId, String userId, byte[] audioData, long sequenceNumber) {
        if (!isRunning.get() || socket == null || socket.isClosed() || userId == null) return;

        try {
            AudioPacket packet = new AudioPacket(roomId, userId, sequenceNumber, System.currentTimeMillis(), audioData);
            byte[] bytes = packet.toBytes();
            DatagramPacket datagram = new DatagramPacket(bytes, bytes.length, serverAddress, serverUdpPort);
            socket.send(datagram);
            totalBytesTransferred.addAndGet(bytes.length);
        } catch (IOException e) {
            LOGGER.fine("Lỗi gửi gói tin UDP thoại: " + e.getMessage());
        }
    }

    private void receiveLoop() {
        byte[] buffer = new byte[Constants.UDP_MAX_PACKET_SIZE];

        while (isRunning.get() && socket != null && !socket.isClosed()) {
            try {
                DatagramPacket datagram = new DatagramPacket(buffer, buffer.length);
                socket.receive(datagram);
                totalBytesTransferred.addAndGet(datagram.getLength());

                AudioPacket packet = AudioPacket.fromBytes(datagram.getData(), datagram.getLength());
                if (packet != null && packetConsumer != null) {
                    packetConsumer.accept(packet);
                }
            } catch (SocketException e) {
                if (!isRunning.get()) break;
            } catch (Exception e) {
                if (!isRunning.get()) break;
                LOGGER.fine("Lỗi nhận gói tin UDP: " + e.getMessage());
            }
        }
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

    public int getLocalPort() {
        return (socket != null && !socket.isClosed()) ? socket.getLocalPort() : 0;
    }
}
