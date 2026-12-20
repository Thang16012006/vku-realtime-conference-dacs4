package vn.vku.dacs4.client.ui;

import vn.vku.dacs4.client.network.TcpSignalingClient;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/**
 * Hộp thoại Quản lý Phòng chờ duyệt (Waiting Room Manager) dành riêng cho Chủ tọa (Host).
 * Cho phép bật/tắt chế độ phòng chờ và bấm Duyệt / Từ chối từng thành viên xin vào phòng.
 */
public class WaitingRoomDialog extends JDialog {
    private final TcpSignalingClient tcpClient;
    private JCheckBox chkEnabled;
    private JPanel listPanel;

    public WaitingRoomDialog(JFrame parent, TcpSignalingClient tcpClient, boolean initialEnabled) {
        super(parent, "⏳ Quản lý Phòng chờ duyệt (Waiting Room)", false);
        this.tcpClient = tcpClient;
        initUI(initialEnabled);
    }

    private void initUI(boolean initialEnabled) {
        setSize(460, 380);
        setLocationRelativeTo(getOwner());
        setDefaultCloseOperation(HIDE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(new Color(15, 23, 42));
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel top = new JPanel(new BorderLayout(8, 6));
        top.setOpaque(false);

        JLabel lblTitle = new JLabel("⏳ Kiểm soát truy cập Phòng chờ");
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTitle.setForeground(new Color(245, 158, 11));

        chkEnabled = new JCheckBox("Bật chế độ Phòng chờ (Thành viên mới phải đợi Chủ tọa duyệt)");
        chkEnabled.setSelected(initialEnabled);
        chkEnabled.setOpaque(false);
        chkEnabled.setForeground(Color.WHITE);
        chkEnabled.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        chkEnabled.addActionListener(e -> tcpClient.sendToggleWaitingRoom(chkEnabled.isSelected()));

        top.add(lblTitle, BorderLayout.NORTH);
        top.add(chkEnabled, BorderLayout.SOUTH);
        root.add(top, BorderLayout.NORTH);

        listPanel = new JPanel();
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setBackground(new Color(30, 41, 59));
        listPanel.setBorder(new EmptyBorder(10, 10, 10, 10));

        JScrollPane scroll = new JScrollPane(listPanel);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(51, 65, 85)));
        root.add(scroll, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        bottom.setOpaque(false);
        JButton btnClose = new JButton("Đóng");
        btnClose.addActionListener(e -> setVisible(false));
        bottom.add(btnClose);
        root.add(bottom, BorderLayout.SOUTH);

        setContentPane(root);
        updateWaitingList(initialEnabled, List.of());
    }

    public void updateWaitingList(boolean enabled, List<TcpSignalingClient.WaitingUser> users) {
        SwingUtilities.invokeLater(() -> {
            chkEnabled.setSelected(enabled);
            listPanel.removeAll();

            if (users == null || users.isEmpty()) {
                JLabel lblEmpty = new JLabel("Hiện không có ai đang chờ duyệt.");
                lblEmpty.setForeground(new Color(148, 163, 184));
                lblEmpty.setFont(new Font("Segoe UI", Font.ITALIC, 12));
                listPanel.add(lblEmpty);
            } else {
                SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss");
                for (TcpSignalingClient.WaitingUser u : users) {
                    JPanel row = new JPanel(new BorderLayout(8, 0));
                    row.setBackground(new Color(15, 23, 42));
                    row.setBorder(BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(new Color(51, 65, 85)),
                            new EmptyBorder(8, 10, 8, 10)
                    ));
                    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
                    row.setAlignmentX(Component.LEFT_ALIGNMENT);

                    String timeStr = u.requestedAt > 0 ? sdf.format(new Date(u.requestedAt)) : "";
                    JLabel lblInfo = new JLabel("<html><b>" + u.displayName + "</b> (" + u.countryCode + ")<br><span style='color:#94a3b8;font-size:10px'>Xin vào lúc " + timeStr + "</span></html>");
                    lblInfo.setForeground(Color.WHITE);

                    JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
                    btns.setOpaque(false);

                    JButton btnApprove = new JButton("✅ Duyệt");
                    btnApprove.setBackground(new Color(34, 197, 94));
                    btnApprove.setForeground(Color.WHITE);
                    btnApprove.setFont(new Font("Segoe UI", Font.BOLD, 11));
                    btnApprove.addActionListener(e -> tcpClient.sendApproveWaitingUser(u.pendingId));

                    JButton btnDeny = new JButton("❌ Từ chối");
                    btnDeny.setBackground(new Color(220, 38, 38));
                    btnDeny.setForeground(Color.WHITE);
                    btnDeny.setFont(new Font("Segoe UI", Font.BOLD, 11));
                    btnDeny.addActionListener(e -> tcpClient.sendDenyWaitingUser(u.pendingId));

                    btns.add(btnApprove);
                    btns.add(btnDeny);

                    row.add(lblInfo, BorderLayout.CENTER);
                    row.add(btns, BorderLayout.EAST);

                    listPanel.add(row);
                    listPanel.add(Box.createVerticalStrut(6));
                }
            }
            listPanel.revalidate();
            listPanel.repaint();
        });
    }
}
