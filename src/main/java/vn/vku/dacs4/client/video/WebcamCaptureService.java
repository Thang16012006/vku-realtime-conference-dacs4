package vn.vku.dacs4.client.video;

import nu.pattern.OpenCV;
import org.opencv.core.Core;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.core.MatOfInt;
import org.opencv.core.Size;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.opencv.videoio.VideoCapture;
import org.opencv.videoio.Videoio;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dịch vụ thu hình Webcam thời gian thực sử dụng OpenCV (org.openpnp:opencv).
 * Mở, đọc khung hình và giải phóng VideoCapture trên CÙNG MỘT LUỒNG duy nhất để tương thích
 * tuyệt đối với COM/DirectShow trên Windows 11, V4L2 trên Ubuntu và AVFoundation trên macOS.
 */
public class WebcamCaptureService {
    private static final Logger LOGGER = Logger.getLogger(WebcamCaptureService.class.getName());
    private static final int FRAME_WIDTH = 320;
    private static final int FRAME_HEIGHT = 240;
    private static final int JPEG_QUALITY = 65;
    private static final long FRAME_INTERVAL_MS = 95; // ~10.5 FPS mượt và nhẹ băng thông TCP

    private static volatile boolean opencvLoaded = false;
    private static volatile String loadError = null;

    public interface FrameListener {
        void onFrameCaptured(BufferedImage image, String base64Jpeg);
        void onError(String message);
    }

    private final AtomicBoolean running = new AtomicBoolean(false);
    private Thread captureThread;

    private static synchronized boolean ensureOpenCvLoaded() {
        if (opencvLoaded) return true;
        try {
            OpenCV.loadLocally();
            opencvLoaded = true;
            loadError = null;
            return true;
        } catch (Throwable t) {
            loadError = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            LOGGER.log(Level.WARNING, "Không thể nạp thư viện native OpenCV: " + loadError, t);
            return false;
        }
    }

    public boolean start(FrameListener listener) {
        if (running.get()) return true;

        if (!ensureOpenCvLoaded()) {
            if (listener != null) {
                listener.onError("Không thể khởi tạo thư viện OpenCV cho Webcam: " + loadError);
            }
            return false;
        }

        running.set(true);
        CountDownLatch readyLatch = new CountDownLatch(1);
        AtomicBoolean openedOk = new AtomicBoolean(false);
        AtomicReference<String> initError = new AtomicReference<>(null);

        captureThread = new Thread(() -> runSingleThreadCapture(listener, readyLatch, openedOk, initError), "Webcam-Capture-Thread");
        captureThread.setDaemon(true);
        captureThread.start();

        try {
            readyLatch.await(8, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {}

        if (!openedOk.get()) {
            running.set(false);
            String err = initError.get();
            if (listener != null) {
                listener.onError(err != null ? err
                        : "Không thể mở Webcam trên thiết bị (có thể đang bị ứng dụng khác chiếm giữ hoặc chưa bật quyền Camera trong Windows Settings).");
            }
            return false;
        }
        return true;
    }

    private void runSingleThreadCapture(FrameListener listener, CountDownLatch readyLatch,
                                        AtomicBoolean openedOk, AtomicReference<String> initError) {
        VideoCapture vc = null;
        Mat rawFrame = new Mat();
        Mat flippedFrame = new Mat();
        Mat resizedFrame = new Mat();
        MatOfByte jpegBuffer = new MatOfByte();
        MatOfInt encodeParams = new MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, JPEG_QUALITY);

        try {
            vc = openBestCameraOnCurrentThread(rawFrame);
            if (vc == null) {
                initError.set("Không tìm thấy Webcam hoạt động (hãy kiểm tra công tắc che camera / quyền Camera trong Windows Settings).");
                readyLatch.countDown();
                return;
            }

            openedOk.set(true);
            readyLatch.countDown();

            // Phát ngay khung hình đầu tiên vừa đọc thành công
            emitFrame(rawFrame, flippedFrame, resizedFrame, jpegBuffer, encodeParams, listener);

            int consecutiveFailures = 0;
            while (running.get() && vc.isOpened()) {
                long t0 = System.currentTimeMillis();

                if (!vc.read(rawFrame) || rawFrame.empty()) {
                    consecutiveFailures++;
                    if (consecutiveFailures > 30) {
                        if (listener != null && running.get()) {
                            listener.onError("Mất tín hiệu hình ảnh từ Webcam!");
                        }
                        break;
                    }
                    Thread.sleep(40);
                    continue;
                }
                consecutiveFailures = 0;

                emitFrame(rawFrame, flippedFrame, resizedFrame, jpegBuffer, encodeParams, listener);

                long elapsed = System.currentTimeMillis() - t0;
                long sleepMs = Math.max(15, FRAME_INTERVAL_MS - elapsed);
                Thread.sleep(sleepMs);
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable e) {
            LOGGER.log(Level.WARNING, "Lỗi trong vòng lặp thu hình Webcam", e);
            if (!openedOk.get()) {
                initError.set("Lỗi Webcam: " + e.getMessage());
                readyLatch.countDown();
            }
        } finally {
            running.set(false);
            rawFrame.release();
            flippedFrame.release();
            resizedFrame.release();
            jpegBuffer.release();
            encodeParams.release();
            if (vc != null) {
                try { vc.release(); } catch (Throwable ignored) {}
            }
        }
    }

    private VideoCapture openBestCameraOnCurrentThread(Mat firstFrameOut) {
        boolean isWindows = System.getProperty("os.name", "").toLowerCase().contains("win");
        int[] backends = isWindows
                ? new int[]{Videoio.CAP_DSHOW, Videoio.CAP_MSMF, Videoio.CAP_ANY}
                : new int[]{Videoio.CAP_V4L2, Videoio.CAP_ANY};

        for (int backend : backends) {
            VideoCapture vc = null;
            try {
                vc = new VideoCapture(0, backend);
                if (vc.isOpened()) {
                    // Đợi camera khởi động cảm biến và lấy frame đầu tiên
                    for (int attempt = 0; attempt < 15 && running.get(); attempt++) {
                        if (vc.read(firstFrameOut) && !firstFrameOut.empty()) {
                            LOGGER.info("Đã mở Webcam thành công bằng backend=" + backend
                                    + " (" + firstFrameOut.cols() + "x" + firstFrameOut.rows() + ")");
                            return vc;
                        }
                        Thread.sleep(80);
                    }
                }
            } catch (Throwable ignored) {}
            if (vc != null) {
                try { vc.release(); } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private void emitFrame(Mat rawFrame, Mat flippedFrame, Mat resizedFrame,
                           MatOfByte jpegBuffer, MatOfInt encodeParams, FrameListener listener) {
        try {
            if (rawFrame.empty() || !running.get()) return;
            Core.flip(rawFrame, flippedFrame, 1);
            Imgproc.resize(flippedFrame, resizedFrame, new Size(FRAME_WIDTH, FRAME_HEIGHT), 0, 0, Imgproc.INTER_AREA);

            if (Imgcodecs.imencode(".jpg", resizedFrame, jpegBuffer, encodeParams)) {
                byte[] jpegBytes = jpegBuffer.toArray();
                String base64 = Base64.getEncoder().encodeToString(jpegBytes);
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpegBytes));
                if (img != null && listener != null && running.get()) {
                    listener.onFrameCaptured(img, base64);
                }
            }
        } catch (Exception ignored) {}
    }

    public void stop() {
        running.set(false);
        Thread t = captureThread;
        captureThread = null;
        if (t != null) {
            t.interrupt();
            try {
                t.join(1000);
            } catch (InterruptedException ignored) {}
        }
    }

    public boolean isRunning() {
        return running.get();
    }
}
