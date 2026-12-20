package vn.vku.dacs4.server.udp;

import vn.vku.dacs4.common.Constants;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Bộ trộn âm thanh đa luồng và Ghi âm cuộc họp phía Server (Multi-user PCM Audio Mixer -> WAV).
 * Tiếp nhận các luồng PCM 16kHz 16-bit Mono từ nhiều người nói cùng lúc, cộng biên độ theo từng chu kỳ 20ms
 * (kẹp biên độ [-32768, 32767] chống vỡ tiếng) và đóng gói chuẩn tệp âm thanh RIFF/WAVE (.wav).
 */
public class RoomAudioRecorder {
    private static final Logger LOGGER = Logger.getLogger(RoomAudioRecorder.class.getName());

    public static class RecordingResult {
        public final String fileName;
        public final Path filePath;
        public final long fileSize;
        public final long durationSeconds;

        public RecordingResult(String fileName, Path filePath, long fileSize, long durationSeconds) {
            this.fileName = fileName;
            this.filePath = filePath;
            this.fileSize = fileSize;
            this.durationSeconds = durationSeconds;
        }
    }

    private final String roomId;
    private final Path recordingsDir;
    private final Map<String, ConcurrentLinkedQueue<byte[]>> speakerQueues = new ConcurrentHashMap<>();
    private final AtomicBoolean isRecording = new AtomicBoolean(false);

    private ScheduledExecutorService mixerScheduler;
    private Path tempPcmPath;
    private OutputStream pcmOut;
    private long startTimeMs;
    private long totalFramesWritten = 0;

    public RoomAudioRecorder(String roomId, Path recordingsDir) {
        this.roomId = roomId;
        this.recordingsDir = recordingsDir;
    }

    public synchronized boolean start() {
        if (isRecording.get()) return true;
        try {
            Files.createDirectories(recordingsDir);
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
            tempPcmPath = recordingsDir.resolve(roomId + "_" + stamp + ".pcm.tmp");
            pcmOut = new BufferedOutputStream(Files.newOutputStream(tempPcmPath), 16384);

            speakerQueues.clear();
            totalFramesWritten = 0;
            startTimeMs = System.currentTimeMillis();
            isRecording.set(true);

            mixerScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "Audio-Mixer-" + roomId);
                t.setDaemon(true);
                return t;
            });
            // Mỗi 20ms trộn 1 khung 640 bytes (320 mẫu 16-bit tại 16kHz)
            mixerScheduler.scheduleAtFixedRate(this::mixTick, 20, 20, TimeUnit.MILLISECONDS);
            LOGGER.info("Bắt đầu ghi âm cuộc họp cho phòng: " + roomId);
            return true;
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Không thể khởi động ghi âm phòng " + roomId, e);
            return false;
        }
    }

    /**
     * Nạp 1 gói PCM 16-bit Little-Endian từ một người nói trong phòng vào hàng đợi trộn.
     */
    public void feedAudio(String senderId, byte[] pcmData) {
        if (!isRecording.get() || senderId == null || pcmData == null || pcmData.length == 0) return;
        ConcurrentLinkedQueue<byte[]> queue = speakerQueues.computeIfAbsent(senderId, k -> new ConcurrentLinkedQueue<>());
        // Giới hạn tối đa 10 khung (~200ms) để chống trôi đồng bộ
        while (queue.size() >= 10) {
            queue.poll();
        }
        queue.offer(pcmData);
    }

    private void mixTick() {
        if (!isRecording.get() || pcmOut == null) return;

        int frameBytes = Constants.AUDIO_FRAME_SIZE_BYTES; // 640 bytes
        int numSamples = frameBytes / 2; // 320 samples (16-bit)
        int[] mixed = new int[numSamples];
        int activeSpeakers = 0;

        for (ConcurrentLinkedQueue<byte[]> q : speakerQueues.values()) {
            byte[] frame = q.poll();
            if (frame == null) continue;
            activeSpeakers++;
            int samples = Math.min(numSamples, frame.length / 2);
            for (int i = 0; i < samples; i++) {
                short sample = (short) ((frame[i * 2] & 0xFF) | (frame[i * 2 + 1] << 8));
                mixed[i] += sample;
            }
        }

        byte[] outBytes = new byte[frameBytes];
        if (activeSpeakers > 0) {
            for (int i = 0; i < numSamples; i++) {
                int val = mixed[i];
                // Kẹp biên độ 16-bit signed để tránh vỡ tiếng (clipping)
                if (val > 32767) val = 32767;
                else if (val < -32768) val = -32768;
                outBytes[i * 2] = (byte) (val & 0xFF);
                outBytes[i * 2 + 1] = (byte) ((val >> 8) & 0xFF);
            }
        }
        // Nếu không ai nói, ghi khung im lặng (toàn 0) để giữ đúng nhịp thời gian thực của cuộc họp

        try {
            pcmOut.write(outBytes);
            totalFramesWritten++;
        } catch (IOException e) {
            LOGGER.log(Level.FINE, "Lỗi ghi khung PCM tạm cho phòng " + roomId, e);
        }
    }

    /**
     * Dừng ghi âm, đóng gói chuẩn header RIFF/WAVE 44 bytes và xuất file .wav hoàn chỉnh.
     */
    public synchronized RecordingResult stop() {
        if (!isRecording.compareAndSet(true, false)) {
            return null;
        }

        if (mixerScheduler != null) {
            mixerScheduler.shutdown();
            try {
                mixerScheduler.awaitTermination(500, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {}
            mixerScheduler = null;
        }

        try {
            if (pcmOut != null) {
                pcmOut.flush();
                pcmOut.close();
                pcmOut = null;
            }
        } catch (IOException ignored) {}

        speakerQueues.clear();

        if (tempPcmPath == null || !Files.exists(tempPcmPath)) {
            return null;
        }

        try {
            long pcmSize = Files.size(tempPcmPath);
            String wavName = tempPcmPath.getFileName().toString().replace(".pcm.tmp", ".wav");
            Path wavPath = recordingsDir.resolve(wavName);

            writeWavFile(tempPcmPath, wavPath, pcmSize);
            Files.deleteIfExists(tempPcmPath);

            long wavSize = Files.size(wavPath);
            long durationSec = Math.max(1, (totalFramesWritten * 20L) / 1000L);
            LOGGER.info("Đã lưu bản ghi âm cuộc họp: " + wavName + " (" + durationSec + "s, " + wavSize + " bytes)");
            return new RecordingResult(wavName, wavPath, wavSize, durationSec);
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Lỗi đóng gói file WAV cho phòng " + roomId, e);
            return null;
        }
    }

    public boolean isRecording() {
        return isRecording.get();
    }

    public long getStartTimeMs() {
        return startTimeMs;
    }

    /**
     * Ghi tệp WAV chuẩn RIFF/WAVE (PCM 16kHz, 16-bit, Mono).
     */
    public static void writeWavFile(Path pcmSource, Path wavTarget, long pcmDataSize) throws IOException {
        int sampleRate = (int) Constants.AUDIO_SAMPLE_RATE; // 16000
        short channels = (short) Constants.AUDIO_CHANNELS;   // 1
        short bitsPerSample = (short) Constants.AUDIO_SAMPLE_SIZE_BITS; // 16
        int byteRate = sampleRate * channels * bitsPerSample / 8;
        short blockAlign = (short) (channels * bitsPerSample / 8);

        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        // RIFF chunk descriptor
        header.put(new byte[]{'R', 'I', 'F', 'F'});
        header.putInt((int) (36 + pcmDataSize));
        header.put(new byte[]{'W', 'A', 'V', 'E'});
        // fmt sub-chunk
        header.put(new byte[]{'f', 'm', 't', ' '});
        header.putInt(16);              // Subchunk1Size (16 for PCM)
        header.putShort((short) 1);     // AudioFormat (1 = PCM)
        header.putShort(channels);
        header.putInt(sampleRate);
        header.putInt(byteRate);
        header.putShort(blockAlign);
        header.putShort(bitsPerSample);
        // data sub-chunk
        header.put(new byte[]{'d', 'a', 't', 'a'});
        header.putInt((int) pcmDataSize);

        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(wavTarget));
             InputStream in = new BufferedInputStream(Files.newInputStream(pcmSource))) {
            out.write(header.array());
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
        }
    }
}
