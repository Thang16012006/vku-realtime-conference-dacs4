package vn.vku.dacs4.client.ui;

import vn.vku.dacs4.client.audio.JitterBuffer;
import vn.vku.dacs4.client.network.TcpSignalingClient;
import vn.vku.dacs4.client.network.UdpMediaClient;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.Path2D;
import java.util.LinkedList;

/**
 * Cửa sổ Giám sát Chất lượng Mạng Thời gian thực (Real-time Network QoS Monitor).
 * Vẽ 4 đồ thị đường trượt mượt mà bằng Java 2D: Ping RTT (ms), Audio Jitter (ms), Packet Loss (%), và Băng thông UDP/TCP (KB/s).
 */
public class QosMonitorDialog extends JDialog {
    private static final int MAX_SAMPLES = 60;

    private final TcpSignalingClient tcpClient;
    private final UdpMediaClient udpClient;
    private final JitterBuffer jitterBuffer;

    private volatile long latestPingMs = 1;

    private final LiveLineChart chartPing;
    private final LiveLineChart chartJitter;
    private final LiveLineChart chartLoss;
    private final LiveLineChart chartBandwidth;

    private Timer refreshTimer;

    public QosMonitorDialog(JFrame parent, TcpSignalingClient tcpClient, UdpMediaClient udpClient, JitterBuffer jitterBuffer) {
        super(parent, "📈 Giám sát Chất lượng Mạng Realtime (Network QoS Monitor)", false);
        this.tcpClient = tcpClient;
        this.udpClient = udpClient;
        this.jitterBuffer = jitterBuffer;

        this.chartPing = new LiveLineChart("Độ trễ Ping RTT (TCP)", "ms", new Color(34, 197, 94), 50.0);
        this.chartJitter = new LiveLineChart("Biến động độ trễ Jitter (UDP Audio)", "ms", new Color(56, 189, 248), 30.0);
        this.chartLoss = new LiveLineChart("Tỷ lệ mất gói (UDP Packet Loss)", "%", new Color(245, 158, 11), 5.0);
        this.chartBandwidth = new LiveLineChart("Băng thông truyền tải (UDP + TCP)", "KB/s", new Color(168, 85, 247), 64.0);

        initUI();
        startSampling();
    }

    private void initUI() {
        setSize(760, 500);
        setLocationRelativeTo(getOwner());
        setDefaultCloseOperation(HIDE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(new Color(15, 23, 42));
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        JLabel lblHeader = new JLabel("📈 Biểu đồ Đo đạc Chất lượng Mạng Thời gian thực (Cập nhật mỗi 1 giây)");
        lblHeader.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblHeader.setForeground(new Color(56, 189, 248));
        root.add(lblHeader, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(2, 2, 12, 12));
        grid.setOpaque(false);
        grid.add(chartPing);
        grid.add(chartJitter);
        grid.add(chartLoss);
        grid.add(chartBandwidth);
        root.add(grid, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        JLabel lblNote = new JLabel("Mẹo: Hãy bật Micro hoặc Trình chiếu màn hình để quan sát băng thông UDP/TCP tăng trực tiếp trên biểu đồ.");
        lblNote.setForeground(new Color(148, 163, 184));
        lblNote.setFont(new Font("Segoe UI", Font.ITALIC, 11));

        JButton btnClose = new JButton("Đóng");
        btnClose.addActionListener(e -> setVisible(false));
        footer.add(lblNote, BorderLayout.WEST);
        footer.add(btnClose, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
    }

    public void recordPing(long rttMs) {
        this.latestPingMs = rttMs;
    }

    private void startSampling() {
        refreshTimer = new Timer(1000, e -> {
            double jitter = jitterBuffer != null ? jitterBuffer.getJitterMs() : 0.0;
            double loss = jitterBuffer != null ? jitterBuffer.getPacketLossPercent() : 0.0;
            double udpKB = udpClient != null ? udpClient.getBandwidthKBps() : 0.0;
            double tcpKB = tcpClient != null ? tcpClient.getBandwidthKBps() : 0.0;

            chartPing.addSample(latestPingMs, String.format("%d ms", latestPingMs));
            chartJitter.addSample(jitter, String.format("%.1f ms (Đệm: %d)", jitter, jitterBuffer != null ? jitterBuffer.size() : 0));
            chartLoss.addSample(loss, String.format("%.2f%% (%d mất)", loss, jitterBuffer != null ? jitterBuffer.getTotalLost() : 0));
            chartBandwidth.addSample(udpKB + tcpKB, String.format("UDP: %.1f | TCP: %.1f KB/s", udpKB, tcpKB));
        });
        refreshTimer.start();
    }

    public void stopMonitor() {
        if (refreshTimer != null) {
            refreshTimer.stop();
        }
        dispose();
    }

    /**
     * Component biểu đồ đường chạy realtime vẽ thuần bằng Graphics2D (Anti-aliasing + Gradient Fill).
     */
    private static class LiveLineChart extends JPanel {
        private final String title;
        private final String unit;
        private final Color lineColor;
        private final double minMaxScale;
        private final LinkedList<Double> samples = new LinkedList<>();
        private String valueLabel = "0";

        LiveLineChart(String title, String unit, Color lineColor, double minMaxScale) {
            this.title = title;
            this.unit = unit;
            this.lineColor = lineColor;
            this.minMaxScale = minMaxScale;
            setBackground(new Color(30, 41, 59));
            setBorder(BorderFactory.createLineBorder(new Color(51, 65, 85)));
            for (int i = 0; i < MAX_SAMPLES; i++) samples.add(0.0);
        }

        void addSample(double value, String formattedVal) {
            samples.addLast(Math.max(0.0, value));
            while (samples.size() > MAX_SAMPLES) samples.removeFirst();
            this.valueLabel = formattedVal;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            int padTop = 34;
            int padBottom = 18;
            int padLeft = 12;
            int padRight = 12;
            int plotW = Math.max(10, w - padLeft - padRight);
            int plotH = Math.max(10, h - padTop - padBottom);

            // Tiêu đề & Giá trị hiện tại
            g2.setFont(new Font("Segoe UI", Font.BOLD, 12));
            g2.setColor(new Color(226, 232, 240));
            g2.drawString(title, padLeft, 20);

            g2.setFont(new Font("Consolas", Font.BOLD, 12));
            g2.setColor(lineColor);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(valueLabel, w - padRight - fm.stringWidth(valueLabel), 20);

            // Tính thang đo Y tự động
            double maxVal = minMaxScale;
            for (double v : samples) {
                if (v > maxVal) maxVal = v * 1.2;
            }

            // Vẽ lưới ngang
            g2.setColor(new Color(51, 65, 85));
            for (int i = 0; i <= 3; i++) {
                int y = padTop + (plotH * i) / 3;
                g2.drawLine(padLeft, y, padLeft + plotW, y);
            }

            // Vẽ đường đồ thị + nền trong suốt
            Path2D linePath = new Path2D.Double();
            Path2D fillPath = new Path2D.Double();
            int n = samples.size();
            for (int i = 0; i < n; i++) {
                double x = padLeft + (plotW * i) / (double) (n - 1);
                double ratio = Math.min(1.0, samples.get(i) / maxVal);
                double y = padTop + plotH - (ratio * plotH);
                if (i == 0) {
                    linePath.moveTo(x, y);
                    fillPath.moveTo(x, padTop + plotH);
                    fillPath.lineTo(x, y);
                } else {
                    linePath.lineTo(x, y);
                    fillPath.lineTo(x, y);
                }
            }
            fillPath.lineTo(padLeft + plotW, padTop + plotH);
            fillPath.closePath();

            g2.setColor(new Color(lineColor.getRed(), lineColor.getGreen(), lineColor.getBlue(), 45));
            g2.fill(fillPath);

            g2.setColor(lineColor);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(linePath);

            // Nhãn max Y
            g2.setFont(new Font("Segoe UI", Font.PLAIN, 10));
            g2.setColor(new Color(148, 163, 184));
            g2.drawString(String.format("Max: %.0f %s", maxVal, unit), padLeft + 2, padTop + 11);

            g2.dispose();
        }
    }
}
