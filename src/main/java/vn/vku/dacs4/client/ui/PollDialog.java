package vn.vku.dacs4.client.ui;

import vn.vku.dacs4.client.network.TcpSignalingClient;
import vn.vku.dacs4.common.model.PollData;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.*;
import java.util.List;

/**
 * Hộp thoại Bình chọn trực tiếp thời gian thực (Live Poll Dialog).
 * Cho phép Chủ tọa tạo khảo sát, đóng bình chọn; mọi thành viên bấm chọn và xem thanh phần trăm nhảy realtime.
 */
public class PollDialog extends JDialog {
    private final TcpSignalingClient tcpClient;
    private final String selfUserId;
    private final boolean isHost;

    private JPanel activePollContainer;
    private JLabel lblEmptyHint;
    private PollData currentPoll;

    public PollDialog(JFrame parent, TcpSignalingClient tcpClient, String selfUserId, boolean isHost) {
        super(parent, "📊 Bình chọn trực tiếp (Live Poll)", false);
        this.tcpClient = tcpClient;
        this.selfUserId = selfUserId;
        this.isHost = isHost;
        initUI();
    }

    private void initUI() {
        setSize(480, 440);
        setLocationRelativeTo(getOwner());
        setDefaultCloseOperation(HIDE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(new Color(15, 23, 42));
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel lblTitle = new JLabel("📊 Khảo sát & Bình chọn Realtime");
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTitle.setForeground(new Color(56, 189, 248));
        top.add(lblTitle, BorderLayout.WEST);

        if (isHost) {
            JButton btnNewPoll = new JButton("➕ Tạo bình chọn mới");
            btnNewPoll.setFont(new Font("Segoe UI", Font.BOLD, 12));
            btnNewPoll.setBackground(new Color(79, 70, 229));
            btnNewPoll.setForeground(Color.WHITE);
            btnNewPoll.addActionListener(e -> openCreatePollForm());
            top.add(btnNewPoll, BorderLayout.EAST);
        }

        root.add(top, BorderLayout.NORTH);

        activePollContainer = new JPanel();
        activePollContainer.setLayout(new BoxLayout(activePollContainer, BoxLayout.Y_AXIS));
        activePollContainer.setBackground(new Color(30, 41, 59));
        activePollContainer.setBorder(new EmptyBorder(14, 14, 14, 14));

        lblEmptyHint = new JLabel(isHost
                ? "Chưa có bình chọn nào. Bấm 'Tạo bình chọn mới' để bắt đầu!"
                : "Chưa có cuộc bình chọn nào từ Chủ tọa.");
        lblEmptyHint.setForeground(new Color(148, 163, 184));
        lblEmptyHint.setFont(new Font("Segoe UI", Font.ITALIC, 13));
        activePollContainer.add(lblEmptyHint);

        JScrollPane scroll = new JScrollPane(activePollContainer);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(51, 65, 85)));
        root.add(scroll, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        bottom.setOpaque(false);
        JButton btnClose = new JButton("Đóng cửa sổ");
        btnClose.addActionListener(e -> setVisible(false));
        bottom.add(btnClose);
        root.add(bottom, BorderLayout.SOUTH);

        setContentPane(root);
    }

    private void openCreatePollForm() {
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));

        JTextField txtQuestion = new JTextField("Đánh giá chất lượng âm thanh UDP hôm nay?");
        JTextField txtOpt1 = new JTextField("Rất mượt mà, độ trễ thấp");
        JTextField txtOpt2 = new JTextField("Tốt, nghe rõ ràng");
        JTextField txtOpt3 = new JTextField("Bình thường, cần tối ưu thêm");
        JTextField txtOpt4 = new JTextField("");

        form.add(new JLabel("Câu hỏi bình chọn:"));
        form.add(txtQuestion);
        form.add(Box.createVerticalStrut(8));
        form.add(new JLabel("Đáp án 1 (Bắt buộc):"));
        form.add(txtOpt1);
        form.add(new JLabel("Đáp án 2 (Bắt buộc):"));
        form.add(txtOpt2);
        form.add(new JLabel("Đáp án 3 (Tùy chọn):"));
        form.add(txtOpt3);
        form.add(new JLabel("Đáp án 4 (Tùy chọn):"));
        form.add(txtOpt4);

        int res = JOptionPane.showConfirmDialog(this, form, "Tạo Bình chọn trực tiếp", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (res != JOptionPane.OK_OPTION) return;

        String q = txtQuestion.getText().trim();
        List<String> opts = new ArrayList<>();
        for (JTextField tf : new JTextField[]{txtOpt1, txtOpt2, txtOpt3, txtOpt4}) {
            String s = tf.getText().trim();
            if (!s.isEmpty()) opts.add(s);
        }

        if (q.isEmpty() || opts.size() < 2) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập câu hỏi và ít nhất 2 đáp án!", "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
            return;
        }

        tcpClient.sendPollCreate(q, opts);
    }

    public void updatePoll(PollData poll) {
        this.currentPoll = poll;
        SwingUtilities.invokeLater(() -> {
            activePollContainer.removeAll();
            if (poll == null) {
                activePollContainer.add(lblEmptyHint);
            } else {
                JLabel lblQ = new JLabel("<html><body style='width:380px'>" + escape(poll.getQuestion()) + "</body></html>");
                lblQ.setFont(new Font("Segoe UI", Font.BOLD, 15));
                lblQ.setForeground(Color.WHITE);
                lblQ.setAlignmentX(Component.LEFT_ALIGNMENT);
                activePollContainer.add(lblQ);

                int totalVotes = poll.getTotalVotes();
                JLabel lblMeta = new JLabel("Tạo bởi: " + poll.getCreatorName() + " • Tổng phiếu: " + totalVotes + (poll.isClosed() ? " • [ĐÃ ĐÓNG]" : " • [ĐANG MỞ]"));
                lblMeta.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                lblMeta.setForeground(poll.isClosed() ? new Color(245, 158, 11) : new Color(34, 197, 94));
                lblMeta.setAlignmentX(Component.LEFT_ALIGNMENT);
                activePollContainer.add(Box.createVerticalStrut(4));
                activePollContainer.add(lblMeta);
                activePollContainer.add(Box.createVerticalStrut(14));

                int[] counts = poll.getVoteCounts();
                Integer myVote = poll.getVotes() != null ? poll.getVotes().get(selfUserId) : null;

                for (int i = 0; i < poll.getOptions().size(); i++) {
                    final int optIdx = i;
                    String optText = poll.getOptions().get(i);
                    int count = counts[i];
                    int pct = totalVotes > 0 ? Math.round((count * 100.0f) / totalVotes) : 0;
                    boolean selected = (myVote != null && myVote == i);

                    JPanel itemCard = new JPanel(new BorderLayout(6, 4));
                    itemCard.setBackground(selected ? new Color(30, 58, 138) : new Color(15, 23, 42));
                    itemCard.setBorder(BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(selected ? new Color(56, 189, 248) : new Color(51, 65, 85)),
                            new EmptyBorder(8, 10, 8, 10)
                    ));
                    itemCard.setAlignmentX(Component.LEFT_ALIGNMENT);
                    itemCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 68));

                    JPanel rowTop = new JPanel(new BorderLayout());
                    rowTop.setOpaque(false);
                    JLabel lblOpt = new JLabel((selected ? "✅ " : "○ ") + optText);
                    lblOpt.setFont(new Font("Segoe UI", selected ? Font.BOLD : Font.PLAIN, 13));
                    lblOpt.setForeground(Color.WHITE);

                    JButton btnVote = new JButton(selected ? "Đã chọn" : "Chọn");
                    btnVote.setFont(new Font("Segoe UI", Font.BOLD, 11));
                    btnVote.setEnabled(!poll.isClosed());
                    btnVote.setBackground(selected ? new Color(34, 197, 94) : new Color(79, 70, 229));
                    btnVote.setForeground(Color.WHITE);
                    btnVote.addActionListener(e -> tcpClient.sendPollVote(poll.getPollId(), optIdx));

                    rowTop.add(lblOpt, BorderLayout.CENTER);
                    rowTop.add(btnVote, BorderLayout.EAST);

                    JProgressBar bar = new JProgressBar(0, 100);
                    bar.setValue(pct);
                    bar.setStringPainted(true);
                    bar.setString(pct + "% (" + count + " phiếu)");
                    bar.setFont(new Font("Segoe UI", Font.BOLD, 11));
                    bar.setForeground(selected ? new Color(56, 189, 248) : new Color(99, 102, 241));

                    itemCard.add(rowTop, BorderLayout.NORTH);
                    itemCard.add(bar, BorderLayout.SOUTH);

                    activePollContainer.add(itemCard);
                    activePollContainer.add(Box.createVerticalStrut(8));
                }

                if (isHost && !poll.isClosed()) {
                    JButton btnClosePoll = new JButton("🔒 Đóng cuộc bình chọn này");
                    btnClosePoll.setBackground(new Color(217, 119, 6));
                    btnClosePoll.setForeground(Color.WHITE);
                    btnClosePoll.setFont(new Font("Segoe UI", Font.BOLD, 12));
                    btnClosePoll.setAlignmentX(Component.LEFT_ALIGNMENT);
                    btnClosePoll.addActionListener(e -> tcpClient.sendPollClose(poll.getPollId()));
                    activePollContainer.add(Box.createVerticalStrut(6));
                    activePollContainer.add(btnClosePoll);
                }
            }
            activePollContainer.revalidate();
            activePollContainer.repaint();
        });
    }

    private String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public PollData getCurrentPoll() {
        return currentPoll;
    }
}
