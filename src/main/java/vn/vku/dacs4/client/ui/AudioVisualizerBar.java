package vn.vku.dacs4.client.ui;

import javax.swing.*;
import java.awt.*;

/**
 * Thành phần đồ họa hiển thị trực quan mức độ tín hiệu âm thanh thu từ Microphone (Audio Level Meter).
 */
public class AudioVisualizerBar extends JComponent {
    private int level = 0; // 0 đến 100
    private boolean isMuted = false;

    public AudioVisualizerBar() {
        setPreferredSize(new Dimension(140, 14));
        setMinimumSize(new Dimension(80, 10));
    }

    public void setLevel(int level) {
        this.level = Math.max(0, Math.min(100, level));
        repaint();
    }

    public void setMuted(boolean muted) {
        this.isMuted = muted;
        if (muted) {
            this.level = 0;
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int width = getWidth();
        int height = getHeight();

        // Nền thanh đo
        g2.setColor(new Color(40, 44, 52));
        g2.fillRoundRect(0, 0, width, height, 6, 6);

        if (!isMuted && level > 0) {
            int fillWidth = (int) ((level / 100.0) * width);

            Color barColor;
            if (level < 65) {
                barColor = new Color(34, 197, 94); // Xanh lá
            } else if (level < 85) {
                barColor = new Color(245, 158, 11); // Vàng cam
            } else {
                barColor = new Color(239, 68, 68); // Đỏ
            }

            g2.setColor(barColor);
            g2.fillRoundRect(0, 0, fillWidth, height, 6, 6);
        }

        // Viền
        g2.setColor(new Color(70, 75, 85));
        g2.drawRoundRect(0, 0, width - 1, height - 1, 6, 6);

        g2.dispose();
    }
}
