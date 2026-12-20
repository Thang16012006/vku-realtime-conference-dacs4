package vn.vku.dacs4.client.ui;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;

/**
 * Cửa sổ hiển thị màn hình trình chiếu thời gian thực (Screen Share Viewer).
 * Thiết kế theo phong cách Google Meet Presentation với thanh trạng thái Live và bộ căn chỉnh tỷ lệ 16:9 sắc nét.
 */
public class ScreenShareDialog extends JDialog {
    private final ImagePanel imagePanel;
    private final JLabel lblStatus;

    public ScreenShareDialog(Frame owner) {
        super(owner, "Màn hình Trình chiếu Trực tuyến - VKU Conference", false);
        setSize(920, 580);
        setMinimumSize(new Dimension(640, 420));
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(new Color(15, 23, 42));

        // Thanh thông báo phía trên (Top Live Bar như Google Meet)
        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBackground(new Color(30, 41, 59));
        topBar.setBorder(new EmptyBorder(8, 16, 8, 16));

        JPanel leftBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        leftBox.setOpaque(false);

        JLabel lblLiveBadge = new JLabel("🔴 LIVE");
        lblLiveBadge.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblLiveBadge.setForeground(new Color(239, 68, 68));

        lblStatus = new JLabel("Màn hình Trình chiếu Trực tuyến (HD)");
        lblStatus.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblStatus.setForeground(Color.WHITE);

        leftBox.add(lblLiveBadge);
        leftBox.add(lblStatus);

        JLabel lblHint = new JLabel("Kéo giãn cửa sổ để phóng to/thu nhỏ màn hình");
        lblHint.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblHint.setForeground(new Color(148, 163, 184));

        topBar.add(leftBox, BorderLayout.WEST);
        topBar.add(lblHint, BorderLayout.EAST);
        root.add(topBar, BorderLayout.NORTH);

        imagePanel = new ImagePanel();
        root.add(imagePanel, BorderLayout.CENTER);

        setContentPane(root);
    }

    public void setPresenterInfo(String presenterName) {
        lblStatus.setText("Màn hình của " + presenterName + " đang trình chiếu");
    }

    public void setImageDirect(BufferedImage img) {
        if (img != null) {
            imagePanel.setImage(img);
            if (!isVisible()) {
                setVisible(true);
            }
        }
    }

    public void updateFrame(String base64Jpeg) {
        if (base64Jpeg == null || base64Jpeg.isBlank()) return;

        try {
            byte[] bytes = Base64.getDecoder().decode(base64Jpeg);
            ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
            BufferedImage img = ImageIO.read(bais);
            if (img != null) {
                imagePanel.setImage(img);
                if (!isVisible()) {
                    setVisible(true);
                }
            }
        } catch (Exception ignored) {}
    }

    private static class ImagePanel extends JPanel {
        private BufferedImage image;

        public ImagePanel() {
            setBackground(new Color(10, 15, 29));
        }

        public void setImage(BufferedImage img) {
            this.image = img;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (image == null) {
                g.setColor(new Color(148, 163, 184));
                g.setFont(new Font("Segoe UI", Font.PLAIN, 14));
                g.drawString("Đang đồng bộ luồng hình ảnh trình chiếu thời gian thực...", 30, 40);
                return;
            }

            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            int panelW = getWidth();
            int panelH = getHeight();
            int imgW = image.getWidth();
            int imgH = image.getHeight();

            double scale = Math.min((double) panelW / imgW, (double) panelH / imgH);
            int drawW = (int) (imgW * scale);
            int drawH = (int) (imgH * scale);
            int x = (panelW - drawW) / 2;
            int y = (panelH - drawH) / 2;

            g2.drawImage(image, x, y, drawW, drawH, null);
        }
    }
}
