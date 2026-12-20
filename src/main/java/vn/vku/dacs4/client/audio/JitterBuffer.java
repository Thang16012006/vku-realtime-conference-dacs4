package vn.vku.dacs4.client.audio;

import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.model.AudioPacket;

import java.util.PriorityQueue;

/**
 * Bộ đệm chống rung lắc và trễ gói tin âm thanh (Jitter Buffer).
 * Sắp xếp các gói tin UDP bị đảo lộn thứ tự theo Sequence Number,
 * đồng thời đo đạc thông số QoS thời gian thực: RFC 3550 Jitter (ms) và Packet Loss (%).
 */
public class JitterBuffer {
    private final PriorityQueue<AudioPacket> packetQueue = new PriorityQueue<>();
    private final int targetPackets;
    private final int maxPackets;
    private long lastPlayedSequence = -1;
    private boolean isBuffering = true;

    // Thống kê QoS mạng UDP
    private long totalReceived = 0;
    private long totalLost = 0;
    private long highestSeqSeen = -1;
    private long lastArrivalMs = -1;
    private long lastPacketTimestampMs = -1;
    private double smoothedJitterMs = 0.0;

    public JitterBuffer() {
        this(3, Constants.JITTER_BUFFER_MAX_PACKETS);
    }

    public JitterBuffer(int targetPackets, int maxPackets) {
        this.targetPackets = targetPackets;
        this.maxPackets = maxPackets;
    }

    public synchronized void push(AudioPacket packet) {
        if (packet == null || packet.getAudioData().length == 0) return;

        long now = System.currentTimeMillis();
        long seq = packet.getSequenceNumber();

        // Cập nhật chỉ số Jitter theo công thức RFC 3550: J(i) = J(i-1) + (|D| - J(i-1))/16
        if (lastArrivalMs != -1 && lastPacketTimestampMs != -1) {
            long arrivalDiff = now - lastArrivalMs;
            long sentDiff = packet.getTimestamp() - lastPacketTimestampMs;
            double d = Math.abs(arrivalDiff - sentDiff);
            if (d < 1000.0) { // Bỏ qua nhiễu khi chuyển người nói
                smoothedJitterMs += (d - smoothedJitterMs) / 16.0;
            }
        }
        lastArrivalMs = now;
        lastPacketTimestampMs = packet.getTimestamp();

        // Cập nhật tỷ lệ mất gói dựa trên bước nhảy Sequence Number
        totalReceived++;
        if (highestSeqSeen != -1 && seq > highestSeqSeen + 1 && (seq - highestSeqSeen) < 50) {
            totalLost += (seq - highestSeqSeen - 1);
        }
        if (seq > highestSeqSeen) {
            highestSeqSeen = seq;
        }

        if (lastPlayedSequence != -1 && seq <= lastPlayedSequence) {
            return;
        }

        packetQueue.offer(packet);

        while (packetQueue.size() > maxPackets) {
            packetQueue.poll();
        }

        if (isBuffering && packetQueue.size() >= targetPackets) {
            isBuffering = false;
        }
    }

    public synchronized byte[] poll() {
        if (isBuffering) {
            return null;
        }

        if (packetQueue.isEmpty()) {
            isBuffering = true;
            return null;
        }

        AudioPacket packet = packetQueue.poll();
        if (packet != null) {
            lastPlayedSequence = packet.getSequenceNumber();
            return packet.getAudioData();
        }
        return null;
    }

    public synchronized void clear() {
        packetQueue.clear();
        lastPlayedSequence = -1;
        isBuffering = true;
        totalReceived = 0;
        totalLost = 0;
        highestSeqSeen = -1;
        lastArrivalMs = -1;
        lastPacketTimestampMs = -1;
        smoothedJitterMs = 0.0;
    }

    public synchronized int size() {
        return packetQueue.size();
    }

    public synchronized double getJitterMs() {
        return smoothedJitterMs;
    }

    public synchronized long getTotalReceived() {
        return totalReceived;
    }

    public synchronized long getTotalLost() {
        return totalLost;
    }

    public synchronized double getPacketLossPercent() {
        long total = totalReceived + totalLost;
        if (total == 0) return 0.0;
        return (totalLost * 100.0) / total;
    }
}
