package vn.vku.dacs4.client.audio;

import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.model.AudioPacket;

import javax.sound.sampled.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dịch vụ phát âm thanh thời gian thực ra loa/tai nghe máy tính sử dụng SourceDataLine.
 * Kết hợp cùng JitterBuffer để bảo đảm chất lượng âm thanh liên tục và mượt mà.
 */
public class AudioPlaybackService {
    private static final Logger LOGGER = Logger.getLogger(AudioPlaybackService.class.getName());

    private final JitterBuffer jitterBuffer = new JitterBuffer();
    private SourceDataLine line;
    private Thread playbackThread;
    private final AtomicBoolean isRunning = new AtomicBoolean(false);
    private volatile float volumeFactor = 1.0f; // 0.0 đến 1.5

    public synchronized boolean start() {
        if (isRunning.get()) return true;

        AudioFormat format = new AudioFormat(
                Constants.AUDIO_SAMPLE_RATE,
                Constants.AUDIO_SAMPLE_SIZE_BITS,
                Constants.AUDIO_CHANNELS,
                Constants.AUDIO_SIGNED,
                Constants.AUDIO_BIG_ENDIAN
        );

        DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
        if (!AudioSystem.isLineSupported(info)) {
            LOGGER.warning("Thiết bị Loa/Tai nghe không hỗ trợ định dạng âm thanh này!");
            return false;
        }

        try {
            line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(format, Constants.AUDIO_FRAME_SIZE_BYTES * 6);
            line.start();
        } catch (LineUnavailableException e) {
            LOGGER.log(Level.WARNING, "Không thể mở cổng phát âm thanh SourceDataLine", e);
            return false;
        }

        isRunning.set(true);
        jitterBuffer.clear();
        playbackThread = new Thread(this::playbackLoop, "Audio-Playback-Thread");
        playbackThread.setDaemon(true);
        playbackThread.start();
        LOGGER.info("Dịch vụ phát âm thanh ra loa đã bắt đầu.");
        return true;
    }

    public synchronized void stop() {
        isRunning.set(false);
        if (line != null) {
            try {
                line.stop();
                line.flush();
                line.close();
            } catch (Exception ignored) {}
            line = null;
        }
        if (playbackThread != null) {
            try {
                playbackThread.join(500);
            } catch (InterruptedException ignored) {}
            playbackThread = null;
        }
        jitterBuffer.clear();
        LOGGER.info("Dịch vụ phát âm thanh ra loa đã dừng.");
    }

    public void feedAudioPacket(AudioPacket packet) {
        if (isRunning.get()) {
            jitterBuffer.push(packet);
        }
    }

    private void playbackLoop() {
        while (isRunning.get() && line != null && line.isOpen()) {
            byte[] chunk = jitterBuffer.poll();
            if (chunk != null) {
                // Áp dụng điều chỉnh âm lượng nếu khác 1.0
                if (Math.abs(volumeFactor - 1.0f) > 0.05f) {
                    chunk = applyVolume(chunk, volumeFactor);
                }
                line.write(chunk, 0, chunk.length);
            } else {
                try {
                    Thread.sleep(10); // Nghỉ ngắn 10ms khi chờ gói tin mới
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
    }

    private byte[] applyVolume(byte[] audioData, float factor) {
        byte[] output = new byte[audioData.length];
        for (int i = 0; i < audioData.length - 1; i += 2) {
            short sample = (short) ((audioData[i] & 0xFF) | (audioData[i + 1] << 8));
            int scaled = Math.round(sample * factor);
            scaled = Math.max(-32768, Math.min(32767, scaled)); // Kẹp khoảng 16-bit signed
            output[i] = (byte) (scaled & 0xFF);
            output[i + 1] = (byte) ((scaled >> 8) & 0xFF);
        }
        return output;
    }

    public void setVolume(int volumePercent) {
        this.volumeFactor = Math.max(0.0f, Math.min(1.5f, volumePercent / 100.0f));
    }

    public JitterBuffer getJitterBuffer() {
        return jitterBuffer;
    }
}
