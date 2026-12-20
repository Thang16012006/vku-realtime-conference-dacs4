package vn.vku.dacs4.client.audio;

import vn.vku.dacs4.common.Constants;

import javax.sound.sampled.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dịch vụ thu âm thanh từ Microphone máy tính sử dụng Java Sound API (TargetDataLine).
 * Định dạng: PCM 16.000 Hz, 16-bit, Mono, Signed, Little-Endian.
 * Cung cấp tính toán năng lượng âm lượng (RMS) thời gian thực cho thanh hiển thị sóng âm.
 */
public class AudioCaptureService {
    private static final Logger LOGGER = Logger.getLogger(AudioCaptureService.class.getName());

    public interface AudioDataListener {
        void onAudioChunk(byte[] audioData, long sequenceNumber);
        void onAudioLevel(int levelPercent); // 0 đến 100%
    }

    private final AudioDataListener listener;
    private TargetDataLine line;
    private Thread captureThread;
    private final AtomicBoolean isRunning = new AtomicBoolean(false);
    private final AtomicBoolean isMuted = new AtomicBoolean(false);
    private long sequenceCounter = 0;

    public AudioCaptureService(AudioDataListener listener) {
        this.listener = listener;
    }

    public synchronized boolean start() {
        if (isRunning.get()) return true;

        AudioFormat format = new AudioFormat(
                Constants.AUDIO_SAMPLE_RATE,
                Constants.AUDIO_SAMPLE_SIZE_BITS,
                Constants.AUDIO_CHANNELS,
                Constants.AUDIO_SIGNED,
                Constants.AUDIO_BIG_ENDIAN
        );

        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        if (!AudioSystem.isLineSupported(info)) {
            LOGGER.warning("Hệ thống không hỗ trợ thiết bị Microphone với định dạng chuẩn này!");
            return false;
        }

        try {
            line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(format, Constants.AUDIO_FRAME_SIZE_BYTES * 4);
            line.start();
        } catch (LineUnavailableException e) {
            LOGGER.log(Level.WARNING, "Không thể mở cổng thu Microphone (thiết bị đang bận hoặc bị khóa)", e);
            return false;
        }

        isRunning.set(true);
        captureThread = new Thread(this::captureLoop, "Audio-Capture-Thread");
        captureThread.setDaemon(true);
        captureThread.start();
        LOGGER.info("Dịch vụ thu âm thanh Microphone đã bắt đầu.");
        return true;
    }

    public synchronized void stop() {
        isRunning.set(false);
        if (line != null) {
            try {
                line.stop();
                line.close();
            } catch (Exception ignored) {}
            line = null;
        }
        if (captureThread != null) {
            try {
                captureThread.join(500);
            } catch (InterruptedException ignored) {}
            captureThread = null;
        }
        LOGGER.info("Dịch vụ thu âm thanh Microphone đã dừng.");
    }

    private void captureLoop() {
        byte[] buffer = new byte[Constants.AUDIO_FRAME_SIZE_BYTES];

        while (isRunning.get() && line != null && line.isOpen()) {
            int bytesRead = line.read(buffer, 0, buffer.length);
            if (bytesRead <= 0) continue;

            int level = calculateRmsPercent(buffer, bytesRead);
            if (listener != null) {
                listener.onAudioLevel(level);
            }

            // Nếu người dùng không tắt micro thì đóng gói gửi đi
            if (!isMuted.get()) {
                byte[] chunk = new byte[bytesRead];
                System.arraycopy(buffer, 0, chunk, 0, bytesRead);
                long seq = ++sequenceCounter;

                if (listener != null) {
                    listener.onAudioChunk(chunk, seq);
                }
            }
        }
    }

    /**
     * Tính toán năng lượng âm thanh trung bình (Root Mean Square) để hiển thị thanh âm lượng.
     */
    private int calculateRmsPercent(byte[] audioData, int length) {
        long sum = 0;
        int samples = length / 2; // 16-bit = 2 bytes per sample
        for (int i = 0; i < length - 1; i += 2) {
            short sample = (short) ((audioData[i] & 0xFF) | (audioData[i + 1] << 8));
            sum += (long) sample * sample;
        }
        double rms = Math.sqrt((double) sum / Math.max(1, samples));
        // Thang đo logarit gần gũi với tai người (0 đến 100)
        int percent = (int) Math.min(100, (rms / 32768.0) * 350.0);
        return percent;
    }

    public void setMuted(boolean muted) {
        this.isMuted.set(muted);
    }

    public boolean isMuted() {
        return this.isMuted.get();
    }
}
