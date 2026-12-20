package vn.vku.dacs4.client.ui;

import vn.vku.dacs4.common.model.Participant;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;

/**
 * Thẻ hiển thị thông tin trực quan cho từng thành viên tham gia trong phòng họp.
 * Bao gồm: Avatar chữ cái đầu, Tên, Cờ quốc gia/Khu vực, Trạng thái Micro, và nút Mời rời phòng (cho Chủ tọa).
 */
public class ParticipantCard extends JPanel {
    private final Participant participant;
    private final boolean isSelf;
    private final boolean isCurrentUserHost;
    private final Consumer<String> onKickAction;

    private JLabel lblMicStatus;
    private JLabel lblCamStatus;
    private AvatarPanel avatarPanel;

    public ParticipantCard(Participant participant, boolean isSelf, boolean isCurrentUserHost, Consumer<String> onKickAction) {
        this.participant = participant;
        this.isSelf = isSelf;
        this.isCurrentUserHost = isCurrentUserHost;
        this.onKickAction = onKickAction;

        initUI();
    }

    private void initUI() {
        setLayout(new BorderLayout(8, 6));
        setPreferredSize(new Dimension(245, 255));
        setMaximumSize(new Dimension(265, 275));
        setBackground(new Color(30, 41, 59));
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(51, 65, 85), 1, true),
                new EmptyBorder(10, 10, 10, 10)
        ));

        // 1. AVATAR TRÒN Ở GIỮA
        avatarPanel = new AvatarPanel(getInitials(participant.getDisplayName()), participant.isMicMuted(), !participant.isCamMuted());
        add(avatarPanel, BorderLayout.CENTER);

        // 2. KHỐI THÔNG TIN BÊN DƯỚI
        JPanel infoPanel = new JPanel();
        infoPanel.setLayout(new BoxLayout(infoPanel, BoxLayout.Y_AXIS));
        infoPanel.setOpaque(false);

        // Tên hiển thị
        String nameText = participant.getDisplayName() + (isSelf ? " (Bạn)" : "");
        JLabel lblName = new JLabel(nameText);
        lblName.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblName.setForeground(Color.WHITE);
        lblName.setAlignmentX(Component.CENTER_ALIGNMENT);
        infoPanel.add(lblName);

        // Huy hiệu Chủ tọa & Cờ Quốc gia
        JPanel badgeRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 4));
        badgeRow.setOpaque(false);

        JLabel lblCountry = new JLabel(LanguageManager.getCountryEmoji(participant.getCountryCode()));
        lblCountry.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblCountry.setForeground(new Color(148, 163, 184));
        badgeRow.add(lblCountry);

        if (participant.isHost()) {
            JLabel lblHost = new JLabel("Chủ tọa");
            lblHost.setFont(new Font("Segoe UI", Font.BOLD, 10));
            lblHost.setForeground(new Color(56, 189, 248));
            badgeRow.add(lblHost);
        }
        infoPanel.add(badgeRow);

        // Trạng thái Micro & Camera
        JPanel statusRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 2));
        statusRow.setOpaque(false);

        lblMicStatus = new JLabel(participant.isMicMuted() ? "🔇 Mic Tắt" : "🎙 Mic Bật");
        lblMicStatus.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblMicStatus.setForeground(participant.isMicMuted() ? new Color(239, 68, 68) : new Color(34, 197, 94));

        lblCamStatus = new JLabel(participant.isCamMuted() ? "🚫 Cam Tắt" : "📹 Cam Bật");
        lblCamStatus.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblCamStatus.setForeground(participant.isCamMuted() ? new Color(148, 163, 184) : new Color(56, 189, 248));

        statusRow.add(lblMicStatus);
        statusRow.add(lblCamStatus);
        infoPanel.add(statusRow);

        // Nút Mời rời phòng (chỉ hiện cho Chủ tọa đối với người khác)
        if (isCurrentUserHost && !isSelf) {
            JButton btnKick = new JButton("Mời ra");
            btnKick.setFont(new Font("Segoe UI", Font.PLAIN, 10));
            btnKick.setForeground(Color.WHITE);
            btnKick.setBackground(new Color(185, 28, 28));
            btnKick.setAlignmentX(Component.CENTER_ALIGNMENT);
            btnKick.addActionListener(e -> {
                int confirm = JOptionPane.showConfirmDialog(
                        this,
                        "Bạn có chắc chắn muốn mời " + participant.getDisplayName() + " ra khỏi phòng?",
                        "Xác nhận",
                        JOptionPane.YES_NO_OPTION
                );
                if (confirm == JOptionPane.YES_OPTION && onKickAction != null) {
                    onKickAction.accept(participant.getUserId());
                }
            });
            infoPanel.add(Box.createVerticalStrut(4));
            infoPanel.add(btnKick);
        }

        add(infoPanel, BorderLayout.SOUTH);
    }

    public void updateState(Participant p) {
        participant.setMicMuted(p.isMicMuted());
        participant.setCamMuted(p.isCamMuted());
        lblMicStatus.setText(p.isMicMuted() ? "🔇 Mic Tắt" : "🎙 Mic Bật");
        lblMicStatus.setForeground(p.isMicMuted() ? new Color(239, 68, 68) : new Color(34, 197, 94));
        lblCamStatus.setText(p.isCamMuted() ? "🚫 Cam Tắt" : "📹 Cam Bật");
        lblCamStatus.setForeground(p.isCamMuted() ? new Color(148, 163, 184) : new Color(56, 189, 248));
        if (p.isCamMuted()) {
            avatarPanel.clearVideoFrame();
        }
        avatarPanel.setState(p.isMicMuted(), !p.isCamMuted());
        repaint();
    }

    public void setVideoFrame(BufferedImage frame) {
        if (frame == null) {
            avatarPanel.clearVideoFrame();
            return;
        }
        participant.setCamMuted(false);
        lblCamStatus.setText("📹 Cam Bật");
        lblCamStatus.setForeground(new Color(56, 189, 248));
        avatarPanel.setVideoFrame(frame);
    }

    public void clearVideoFrame() {
        avatarPanel.clearVideoFrame();
    }

    private String getInitials(String name) {
        if (name == null || name.isBlank()) return "VK";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        return ("" + parts[0].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase();
    }

    private static class AvatarPanel extends JPanel {
        private final String initials;
        private boolean isMuted;
        private boolean isCamActive;
        private volatile BufferedImage videoFrame;

        public AvatarPanel(String initials, boolean isMuted, boolean isCamActive) {
            this.initials = initials;
            this.isMuted = isMuted;
            this.isCamActive = isCamActive;
            setOpaque(false);
            setPreferredSize(new Dimension(220, 155));
        }

        public void setState(boolean muted, boolean camActive) {
            this.isMuted = muted;
            this.isCamActive = camActive;
            if (!camActive) {
                this.videoFrame = null;
            }
            repaint();
        }

        public void setVideoFrame(BufferedImage frame) {
            this.videoFrame = frame;
            this.isCamActive = true;
            repaint();
        }

        public void clearVideoFrame() {
            this.videoFrame = null;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

            BufferedImage frame = this.videoFrame;
            if (isCamActive && frame != null) {
                int pad = 2;
                int w = getWidth() - pad * 2;
                int h = getHeight() - pad * 2;
                Shape clip = new RoundRectangle2D.Float(pad, pad, w, h, 14, 14);
                g2.setClip(clip);

                // Vẽ ảnh video phủ đẹp khung hình (center-crop giữ đúng tỷ lệ)
                double panelRatio = (double) w / Math.max(1, h);
                double imgRatio = (double) frame.getWidth() / Math.max(1, frame.getHeight());
                int drawW, drawH, drawX, drawY;
                if (imgRatio > panelRatio) {
                    drawH = h;
                    drawW = (int) Math.round(h * imgRatio);
                    drawX = pad - (drawW - w) / 2;
                    drawY = pad;
                } else {
                    drawW = w;
                    drawH = (int) Math.round(w / imgRatio);
                    drawX = pad;
                    drawY = pad - (drawH - h) / 2;
                }
                g2.drawImage(frame, drawX, drawY, drawW, drawH, null);

                // Huy hiệu LIVE góc trên trái
                g2.setColor(new Color(220, 38, 38, 215));
                g2.fillRoundRect(pad + 6, pad + 6, 42, 16, 8, 8);
                g2.setColor(Color.WHITE);
                g2.setFont(new Font("Segoe UI", Font.BOLD, 10));
                g2.drawString("● CAM", pad + 10, pad + 18);

                g2.setClip(null);
                g2.setStroke(new BasicStroke(2.2f));
                g2.setColor(isMuted ? new Color(56, 189, 248) : new Color(34, 197, 94));
                g2.draw(clip);
                g2.dispose();
                return;
            }

            int size = Math.min(getWidth(), getHeight()) - 20;
            int x = (getWidth() - size) / 2;
            int y = (getHeight() - size) / 2;

            // Vòng tròn avatar nền (khi bật cam đổi màu gradient cyan hiện đại)
            if (isCamActive) {
                GradientPaint gp = new GradientPaint(x, y, new Color(14, 165, 233), x + size, y + size, new Color(79, 70, 229));
                g2.setPaint(gp);
            } else {
                g2.setColor(new Color(51, 65, 85));
            }
            g2.fillOval(x, y, size, size);

            // Viền chỉ báo trạng thái: Nếu mở Cam thì viền cyan dày, nếu tắt Cam thì viền Mic
            g2.setStroke(new BasicStroke(isCamActive ? 4 : 3));
            if (isCamActive) {
                g2.setColor(new Color(56, 189, 248));
            } else {
                g2.setColor(isMuted ? new Color(239, 68, 68) : new Color(34, 197, 94));
            }
            g2.drawOval(x, y, size, size);

            // Chữ viết tắt tên
            g2.setColor(Color.WHITE);
            g2.setFont(new Font("Segoe UI", Font.BOLD, size / 3));
            FontMetrics fm = g2.getFontMetrics();
            int tx = x + (size - fm.stringWidth(initials)) / 2;
            int ty = y + (size + fm.getAscent() - fm.getDescent()) / 2;
            g2.drawString(initials, tx, ty);

            // Huy hiệu Camera nhỏ ở góc dưới nếu đang bật Camera
            if (isCamActive) {
                int badgeSize = 20;
                int bx = x + size - badgeSize;
                int by = y + size - badgeSize;
                g2.setColor(new Color(14, 165, 233));
                g2.fillOval(bx, by, badgeSize, badgeSize);
                g2.setColor(Color.WHITE);
                g2.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 11));
                g2.drawString("📷", bx + 3, by + 14);
            }

            g2.dispose();
        }
    }
}
