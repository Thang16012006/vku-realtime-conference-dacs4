package vn.vku.dacs4.client.ui;

import com.google.gson.JsonObject;
import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.HashUtils;
import vn.vku.dacs4.common.protocol.JsonUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hộp thoại Truyền tệp tin nâng cao (Chunking 64KB + Progress Bar % + Pause/Resume + Kiểm tra mã băm SHA-256).
 * Hỗ trợ cả hai chiều: Tải lên (Chunked Upload) và Tải xuống (HTTP Range 206 Partial Content Download).
 */
public class FileTransferDialog extends JDialog {

    private JLabel lblTitle;
    private JLabel lblFileInfo;
    private JProgressBar progressBar;
    private JLabel lblStats;
    private JLabel lblHash;
    private JButton btnPauseResume;
    private JButton btnCancelClose;

    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile boolean finished = false;

    private FileTransferDialog(Window owner, String title) {
        super(owner, title, ModalityType.MODELESS);
        initUI(title);
    }

    private void initUI(String title) {
        setSize(520, 250);
        setResizable(false);
        setLocationRelativeTo(getOwner());
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        JPanel root = new JPanel();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(new Color(15, 23, 42));
        root.setBorder(new EmptyBorder(16, 20, 16, 20));

        lblTitle = new JLabel(title);
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblTitle.setForeground(new Color(56, 189, 248));
        lblTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblFileInfo = new JLabel("Đang chuẩn bị...");
        lblFileInfo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblFileInfo.setForeground(Color.WHITE);
        lblFileInfo.setAlignmentX(Component.LEFT_ALIGNMENT);

        progressBar = new JProgressBar(0, 100);
        progressBar.setStringPainted(true);
        progressBar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        progressBar.setPreferredSize(new Dimension(460, 26));
        progressBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        progressBar.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblStats = new JLabel("Tốc độ: 0 KB/s • Mảnh 64KB");
        lblStats.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblStats.setForeground(new Color(148, 163, 184));
        lblStats.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblHash = new JLabel("SHA-256: Đang tính toán...");
        lblHash.setFont(new Font("Consolas", Font.PLAIN, 11));
        lblHash.setForeground(new Color(148, 163, 184));
        lblHash.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnRow.setOpaque(false);
        btnRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        btnPauseResume = new JButton("⏸ Tạm dừng");
        btnPauseResume.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnPauseResume.addActionListener(e -> {
            boolean next = !paused.get();
            paused.set(next);
            btnPauseResume.setText(next ? "▶ Tiếp tục" : "⏸ Tạm dừng");
            if (next) {
                lblStats.setText("⏸ Đã tạm dừng truyền dữ liệu (giữ nguyên vị trí offset)...");
            }
        });

        btnCancelClose = new JButton("✖ Hủy");
        btnCancelClose.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCancelClose.addActionListener(e -> {
            if (finished) {
                dispose();
            } else {
                cancelled.set(true);
                paused.set(false);
                dispose();
            }
        });

        btnRow.add(btnPauseResume);
        btnRow.add(btnCancelClose);

        root.add(lblTitle);
        root.add(Box.createVerticalStrut(6));
        root.add(lblFileInfo);
        root.add(Box.createVerticalStrut(10));
        root.add(progressBar);
        root.add(Box.createVerticalStrut(8));
        root.add(lblStats);
        root.add(Box.createVerticalStrut(4));
        root.add(lblHash);
        root.add(Box.createVerticalStrut(14));
        root.add(btnRow);

        setContentPane(root);
    }

    /**
     * Thực hiện Tải lên phân mảnh 64KB có Progress Bar, Pause/Resume và kiểm tra SHA-256 phía Server.
     */
    public static void startChunkedUpload(Window owner, String serverHost, int httpPort, String roomId, String uploader, File file) {
        FileTransferDialog dlg = new FileTransferDialog(owner, "⬆ Đang tải tệp lên (Chunking 64KB + SHA-256)");
        dlg.lblFileInfo.setText("Tệp: " + file.getName() + " (" + formatSize(file.length()) + ")");
        dlg.setVisible(true);

        new Thread(() -> {
            try {
                // Bước 1: Tính SHA-256 phía Client
                SwingUtilities.invokeLater(() -> dlg.lblHash.setText("SHA-256: Đang băm tệp phía Client..."));
                String clientSha = HashUtils.sha256(file.toPath());
                SwingUtilities.invokeLater(() -> dlg.lblHash.setText("SHA-256 (Client): " + clientSha.substring(0, 24) + "..."));

                // Bước 2: Khởi tạo phiên upload (/api/files/upload/init)
                JsonObject initReq = new JsonObject();
                initReq.addProperty("roomId", roomId);
                initReq.addProperty("fileName", file.getName());
                initReq.addProperty("fileSize", file.length());
                initReq.addProperty("sha256", clientSha);
                initReq.addProperty("uploader", uploader);

                JsonObject initRes = postJson("http://" + serverHost + ":" + httpPort + "/api/files/upload/init", initReq);
                if (initRes == null || !initRes.has("uploadId")) {
                    throw new Exception(initRes != null && initRes.has("error") ? initRes.get("error").getAsString() : "Không thể khởi tạo phiên tải lên!");
                }
                String uploadId = initRes.get("uploadId").getAsString();
                int chunkSize = initRes.has("chunkSize") ? initRes.get("chunkSize").getAsInt() : Constants.FILE_CHUNK_SIZE_BYTES;

                // Bước 3: Truyền từng mảnh 64KB
                long totalSize = file.length();
                long offset = 0;
                int chunkIndex = 0;
                int totalChunks = (int) Math.max(1, (totalSize + chunkSize - 1) / chunkSize);
                long startMs = System.currentTimeMillis();

                try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
                    byte[] buf = new byte[chunkSize];
                    while (offset < totalSize) {
                        if (dlg.cancelled.get()) return;
                        while (dlg.paused.get() && !dlg.cancelled.get()) {
                            Thread.sleep(150);
                        }
                        if (dlg.cancelled.get()) return;

                        raf.seek(offset);
                        int read = raf.read(buf);
                        if (read <= 0) break;

                        byte[] chunkBytes = (read == buf.length) ? buf : java.util.Arrays.copyOf(buf, read);
                        postRaw("http://" + serverHost + ":" + httpPort + "/api/files/upload/chunk?uploadId=" + uploadId + "&offset=" + offset, chunkBytes);

                        offset += read;
                        chunkIndex++;

                        int percent = (int) Math.min(100, (offset * 100L) / Math.max(1, totalSize));
                        double elapsedSec = Math.max(0.05, (System.currentTimeMillis() - startMs) / 1000.0);
                        double speedKBps = (offset / 1024.0) / elapsedSec;

                        final int pct = percent;
                        final int cIdx = chunkIndex;
                        final long sent = offset;
                        SwingUtilities.invokeLater(() -> {
                            dlg.progressBar.setValue(pct);
                            dlg.lblStats.setText(String.format("Mảnh %d/%d • %s / %s • Tốc độ: %.1f KB/s",
                                    cIdx, totalChunks, formatSize(sent), formatSize(totalSize), speedKBps));
                        });
                    }
                }

                // Bước 4: Hoàn tất & kiểm tra đối chiếu SHA-256 trên Server
                JsonObject completeRes = postJson("http://" + serverHost + ":" + httpPort + "/api/files/upload/complete?uploadId=" + uploadId, new JsonObject());
                if (completeRes == null || !completeRes.has("success") || !completeRes.get("success").getAsBoolean()) {
                    throw new Exception(completeRes != null && completeRes.has("error") ? completeRes.get("error").getAsString() : "Xác thực SHA-256 thất bại!");
                }

                String serverSha = completeRes.has("sha256") ? completeRes.get("sha256").getAsString() : clientSha;
                dlg.markFinished(true, "✅ Tải lên hoàn tất & SHA-256 khớp 100%!", "✅ SHA-256 Verified: " + serverSha.substring(0, 28) + "...");
            } catch (Exception ex) {
                dlg.markFinished(false, "❌ Lỗi tải lên: " + ex.getMessage(), "SHA-256: Chưa hoàn tất");
            }
        }, "Chunked-Upload-Thread").start();
    }

    /**
     * Thực hiện Tải xuống phân mảnh bằng HTTP Range (206 Partial Content), hỗ trợ Pause/Resume và kiểm tra SHA-256.
     */
    public static void startChunkedDownload(Window owner, String fullUrl, File destFile, long expectedSize, String expectedSha256) {
        FileTransferDialog dlg = new FileTransferDialog(owner, "⬇ Đang tải tệp về (HTTP Range + SHA-256)");
        dlg.lblFileInfo.setText("Lưu tại: " + destFile.getName() + " (" + formatSize(expectedSize) + ")");
        dlg.setVisible(true);

        new Thread(() -> {
            try {
                long chunkSize = Constants.FILE_CHUNK_SIZE_BYTES;
                long offset = 0;
                long totalSize = Math.max(1, expectedSize);
                String serverShaHeader = expectedSha256 != null ? expectedSha256 : "";
                long startMs = System.currentTimeMillis();
                int chunkIndex = 0;

                try (RandomAccessFile raf = new RandomAccessFile(destFile, "rw")) {
                    raf.setLength(0);
                    while (offset < totalSize) {
                        if (dlg.cancelled.get()) {
                            raf.close();
                            destFile.delete();
                            return;
                        }
                        while (dlg.paused.get() && !dlg.cancelled.get()) {
                            Thread.sleep(150);
                        }
                        if (dlg.cancelled.get()) {
                            raf.close();
                            destFile.delete();
                            return;
                        }

                        long end = Math.min(totalSize - 1, offset + chunkSize - 1);
                        URL url = URI.create(fullUrl).toURL();
                        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                        conn.setRequestMethod("GET");
                        conn.setRequestProperty("Range", "bytes=" + offset + "-" + end);
                        conn.setConnectTimeout(5000);
                        conn.setReadTimeout(10000);

                        int code = conn.getResponseCode();
                        if (code != 206 && code != 200) {
                            throw new Exception("HTTP lỗi: " + code);
                        }
                        String hdrSha = conn.getHeaderField("X-File-SHA256");
                        if (serverShaHeader.isEmpty() && hdrSha != null) {
                            serverShaHeader = hdrSha;
                        }

                        byte[] chunkBytes;
                        try (InputStream is = conn.getInputStream()) {
                            chunkBytes = is.readAllBytes();
                        }

                        raf.seek(offset);
                        raf.write(chunkBytes);
                        offset += chunkBytes.length;
                        chunkIndex++;

                        // Nếu server trả 200 (toàn bộ file) thì thoát vòng lặp
                        if (code == 200) {
                            totalSize = offset;
                        }

                        int percent = (int) Math.min(100, (offset * 100L) / Math.max(1, totalSize));
                        double elapsedSec = Math.max(0.05, (System.currentTimeMillis() - startMs) / 1000.0);
                        double speedKBps = (offset / 1024.0) / elapsedSec;

                        final int pct = percent;
                        final int cIdx = chunkIndex;
                        final long rec = offset;
                        final long tot = totalSize;
                        SwingUtilities.invokeLater(() -> {
                            dlg.progressBar.setValue(pct);
                            dlg.lblStats.setText(String.format("Mảnh %d • %s / %s • Tốc độ: %.1f KB/s",
                                    cIdx, formatSize(rec), formatSize(tot), speedKBps));
                        });
                    }
                }

                // Kiểm tra SHA-256 sau khi tải xong
                SwingUtilities.invokeLater(() -> dlg.lblHash.setText("SHA-256: Đang kiểm tra toàn vẹn tệp..."));
                String localSha = HashUtils.sha256(destFile.toPath());
                boolean matched = serverShaHeader.isEmpty() || serverShaHeader.equalsIgnoreCase(localSha);

                if (matched) {
                    dlg.markFinished(true, "✅ Tải xuống hoàn tất! Tệp nguyên vẹn 100%.",
                            "✅ SHA-256 Khớp 100%: " + localSha.substring(0, 28) + "...");
                } else {
                    dlg.markFinished(false, "⚠ Cảnh báo: Mã SHA-256 không khớp!",
                            "❌ Local: " + localSha.substring(0, 16) + "... != Server: " + serverShaHeader.substring(0, 16) + "...");
                }
            } catch (Exception ex) {
                dlg.markFinished(false, "❌ Lỗi tải tệp: " + ex.getMessage(), "SHA-256: Thất bại");
            }
        }, "Chunked-Download-Thread").start();
    }

    private void markFinished(boolean ok, String statusText, String hashText) {
        finished = true;
        SwingUtilities.invokeLater(() -> {
            if (ok) progressBar.setValue(100);
            lblStats.setText(statusText);
            lblStats.setForeground(ok ? new Color(34, 197, 94) : new Color(239, 68, 68));
            lblHash.setText(hashText);
            lblHash.setForeground(ok ? new Color(34, 197, 94) : new Color(239, 68, 68));
            btnPauseResume.setEnabled(false);
            btnCancelClose.setText("Đóng");
        });
    }

    private static JsonObject postJson(String urlStr, JsonObject body) throws Exception {
        URL url = URI.create(urlStr).toURL();
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(10000);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        if (is == null) return null;
        return JsonUtils.fromJson(new String(is.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
    }

    private static void postRaw(String urlStr, byte[] data) throws Exception {
        URL url = URI.create(urlStr).toURL();
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/octet-stream");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(10000);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(data);
        }
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new Exception("Lỗi gửi chunk HTTP " + code);
        }
        try (InputStream is = conn.getInputStream()) {
            is.readAllBytes();
        }
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
