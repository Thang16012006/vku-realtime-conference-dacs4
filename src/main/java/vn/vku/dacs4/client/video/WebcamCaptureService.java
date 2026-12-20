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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dịch vụ thu hình Webcam thời gian thực sử dụng OpenCV (org.openpnp:opencv).
 * Hoạt động ổn định trên Windows 11 (DirectShow/MSMF), Linux Ubuntu (V4L2) và macOS.
 * Tự động thu phóng 320x240, lật gương tự nhiên, nén JPEG nhẹ và phát trực tiếp (~10 FPS).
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
    private VideoCapture capture;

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

        VideoCapture vc = openBestCamera();
        if (vc == null || !vc.isOpened()) {
            if (listener != null) {
                listener.onError("Không tìm thấy Webcam trên thiết bị (hoặc Webcam đang bị ứng dụng khác chiếm giữ / chưa cấp quyền Camera trong Windows Settings).");
            }
            return false;
        }

        vc.set(Videoio.CAP_PROP_FRAME_WIDTH, 640);
        vc.set(Videoio.CAP_PROP_FRAME_HEIGHT, 480);

        this.capture = vc;
        this.running.set(true);

        captureThread = new Thread(() -> captureLoop(listener), "Webcam-Capture-Thread");
        captureThread.setDaemon(true);
        captureThread.start();
        return true;
    }

    private VideoCapture openBestCamera() {
        boolean isWindows = System.getProperty("os.name", "").toLowerCase().contains("win");
        int[] backends = isWindows
                ? new int[]{Videoio.CAP_DSHOW, Videoio.CAP_MSMF, Videoio.CAP_ANY}
                : new int[]{Videoio.CAP_V4L2, Videoio.CAP_ANY};

        for (int backend : backends) {
            try {
                VideoCapture vc = new VideoCapture(0, backend);
                if (vc.isOpened()) {
                    // Đọc thử 1 khung hình để chắc chắn camera thực sự trả ảnh
                    Mat testMat = new Mat();
                    boolean ok = false;
                    for (int attempt = 0; attempt < 5; attempt++) {
                        if (vc.read(testMat) && !testMat.empty()) {
                            ok = true;
                            break;
                        }
                        try { Thread.sleep(60); } catch (InterruptedException ignored) {}
                    }
                    testMat.release();
                    if (ok) {
                        LOGGER.info("Đã mở Webcam thành công bằng backend: " + backend);
                        return vc;
                    }
                    vc.release();
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private void captureLoop(FrameListener listener) {
        Mat rawFrame = new Mat();
        Mat flippedFrame = new Mat();
        Mat resizedFrame = new Mat();
        MatOfByte jpegBuffer = new MatOfByte();
        MatOfInt encodeParams = new MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, JPEG_QUALITY);

        int consecutiveFailures = 0;

        try {
            while (running.get() && capture != null && capture.isOpened()) {
                long t0 = System.currentTimeMillis();

                if (!capture.read(rawFrame) || rawFrame.empty()) {
                    consecutiveFailures++;
                    if (consecutiveFailures > 25) {
                        if (listener != null) {
                            listener.onError("Mất tín hiệu hình ảnh từ Webcam!");
                        }
                        break;
                    }
                    Thread.sleep(50);
                    continue;
                }
                consecutiveFailures = 0;

                // Lật gương ngang như Google Meet / Zoom
                Core.flip(rawFrame, flippedFrame, 1);

                // Thu phóng về 320x240 sắc nét & tiết kiệm băng thông
                Imgproc.resize(flippedFrame, resizedFrame, new Size(FRAME_WIDTH, FRAME_HEIGHT), 0, 0, Imgproc.INTER_AREA);

                // Nén thành JPEG byte[]
                if (Imgcodecs.imencode(".jpg", resizedFrame, jpegBuffer, encodeParams)) {
                    byte[] jpegBytes = jpegBuffer.toArray();
                    String base64 = Base64.getEncoder().encodeToString(jpegBytes);
                    BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpegBytes));
                    if (img != null && listener != null && running.get()) {
                        listener.onFrameCaptured(img, base64);
                    }
                }

                long elapsed = System.currentTimeMillis() - t0;
                long sleepMs = Math.max(15, FRAME_INTERVAL_MS - elapsed);
                Thread.sleep(sleepMs);
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable e) {
            LOGGER.log(Level.WARNING, "Lỗi trong vòng lặp thu hình Webcam", e);
        } finally {
            rawFrame.release();
            flippedFrame.release();
            resizedFrame.release();
            jpegBuffer.release();
            encodeParams.release();
            releaseCamera();
        }
    }

    public void stop() {
        running.set(false);
        if (captureThread != null) {
            captureThread.interrupt();
            try {
                captureThread.join(600);
            } catch (InterruptedException ignored) {}
            captureThread = null;
        }
        releaseCamera();
    }

    private synchronized void releaseCamera() {
        if (capture != null) {
            try {
                capture.release();
            } catch (Throwable ignored) {}
            capture = null;
        }
    }

    public boolean isRunning() {
        return running.get();
    }
}
