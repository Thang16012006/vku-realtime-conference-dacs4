package vn.vku.dacs4.server.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.model.UserAccount;
import vn.vku.dacs4.server.core.ConferenceServer;
import vn.vku.dacs4.server.core.UserDatabaseManager;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.net.URI;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/**
 * Giao diện đồ họa Swing (FlatLaf) cho Quản trị viên máy chủ hội thảo.
 * Cung cấp nút bật/tắt máy chủ, theo dõi thông số thời gian thực, nhật ký sự kiện
 * và bảng quản lý tài khoản SQLite (bảng users).
 */
public class ServerDashboardFrame extends JFrame {
    private final ConferenceServer server;

    private JLabel lblStatus;
    private JLabel lblUptime;
    private JLabel lblRooms;
    private JLabel lblClients;
    private JLabel lblUsers;
    private JLabel lblUdpRate;
    private JLabel lblRam;
    private JButton btnToggle;
    private JButton btnOpenWeb;
    private JTextArea txtLog;
    private JTabbedPane centerTabs;
    private JTable tblUsers;
    private DefaultTableModel usersTableModel;
    private JLabel lblDbPathInfo;
    private Timer metricsTimer;

    public ServerDashboardFrame(ConferenceServer server) {
        this.server = server;
        initUI();
        hookServerLogs();
        hookUserDatabase();
        refreshUsersTable();
        startMetricsTimer();
    }

    private void initUI() {
        setTitle("VKU Conference Server Control Panel - " + Constants.APP_VERSION);
        setSize(850, 580);
        setMinimumSize(new Dimension(750, 480));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel mainPanel = new JPanel(new BorderLayout(12, 12));
        mainPanel.setBorder(new EmptyBorder(16, 16, 16, 16));

        // 1. THANH TIÊU ĐỀ & TRẠNG THÁI (Header)
        JPanel headerPanel = new JPanel(new BorderLayout());
        JPanel titleBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        JLabel lblTitle = new JLabel("HỆ THỐNG MÁY CHỦ HỘI THẢO TRỰC TUYẾN VKU");
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 18));
        lblStatus = new JLabel(" ĐANG DỪNG ");
        lblStatus.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblStatus.setOpaque(true);
        lblStatus.setBackground(new Color(100, 100, 100));
        lblStatus.setForeground(Color.WHITE);
        lblStatus.setBorder(new EmptyBorder(4, 8, 4, 8));

        titleBox.add(lblTitle);
        titleBox.add(lblStatus);

        JPanel actionBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnToggle = new JButton("Khởi động Server");
        btnToggle.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnToggle.setBackground(new Color(34, 139, 34));
        btnToggle.setForeground(Color.WHITE);
        btnToggle.addActionListener(e -> toggleServer());

        btnOpenWeb = new JButton("Mở Web Dashboard");
        btnOpenWeb.setEnabled(false);
        btnOpenWeb.addActionListener(e -> openWebDashboard());

        JButton btnOpenLog = new JButton("Mở file server.log");
        btnOpenLog.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnOpenLog.addActionListener(e -> openLogFile());

        actionBox.add(btnToggle);
        actionBox.add(btnOpenWeb);
        actionBox.add(btnOpenLog);

        headerPanel.add(titleBox, BorderLayout.WEST);
        headerPanel.add(actionBox, BorderLayout.EAST);
        mainPanel.add(headerPanel, BorderLayout.NORTH);

        // 2. THẺ THỐNG KÊ CHỈ SỐ (Metrics Grid)
        JPanel metricsPanel = new JPanel(new GridLayout(1, 6, 10, 0));
        metricsPanel.setBorder(new EmptyBorder(8, 0, 8, 0));

        lblUptime = createMetricCard(metricsPanel, "Thời gian chạy", "0s");
        lblRooms = createMetricCard(metricsPanel, "Phòng hoạt động", "0");
        lblClients = createMetricCard(metricsPanel, "Client kết nối", "0");
        lblUsers = createMetricCard(metricsPanel, "Tài khoản SQLite", "0");
        lblUdpRate = createMetricCard(metricsPanel, "UDP Gói/giây", "0.0");
        lblRam = createMetricCard(metricsPanel, "Bộ nhớ RAM", "0 MB");

        // 3. KHUNG LOG HỆ THỐNG (Log Console)
        JPanel logPanel = new JPanel(new BorderLayout(0, 6));
        logPanel.setBorder(new EmptyBorder(8, 4, 4, 4));
        JPanel logHeader = new JPanel(new BorderLayout());
        JLabel lblLogTitle = new JLabel("Nhật ký sự kiện hệ thống (Real-time Logs):");
        lblLogTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));

        JButton btnClearLog = new JButton("Xóa nhật ký");
        btnClearLog.addActionListener(e -> txtLog.setText(""));

        logHeader.add(lblLogTitle, BorderLayout.WEST);
        logHeader.add(btnClearLog, BorderLayout.EAST);

        txtLog = new JTextArea();
        txtLog.setEditable(false);
        txtLog.setFont(new Font("Consolas", Font.PLAIN, 12));
        txtLog.setBackground(new Color(25, 25, 25));
        txtLog.setForeground(new Color(220, 220, 220));
        JScrollPane scrollPane = new JScrollPane(txtLog);
        scrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);

        logPanel.add(logHeader, BorderLayout.NORTH);
        logPanel.add(scrollPane, BorderLayout.CENTER);

        // 3B. TAB BẢNG TÀI KHOẢN SQLITE (users)
        JPanel usersPanel = createUsersTablePanel();

        centerTabs = new JTabbedPane();
        centerTabs.setFont(new Font("Segoe UI", Font.BOLD, 12));
        centerTabs.addTab("📜 Nhật ký hệ thống (Logs)", logPanel);
        centerTabs.addTab("🗄 Tài khoản SQLite (0)", usersPanel);

        // 4. KẾT NỐI KHỐI TRUNG TÂM
        JPanel centerContainer = new JPanel(new BorderLayout(0, 10));
        centerContainer.add(metricsPanel, BorderLayout.NORTH);
        centerContainer.add(centerTabs, BorderLayout.CENTER);
        mainPanel.add(centerContainer, BorderLayout.CENTER);

        // 5. THANH THÔNG TIN DƯỚI CÙNG (Footer)
        JLabel lblFooter = new JLabel("Cổng lắng nghe: HTTP " + server.getHttpPort() + " | TCP " + server.getTcpPort() + " | UDP " + server.getUdpPort() + " | LAN Discovery " + server.getDiscoveryPort() + "  •  Trường Đại học CNTT&TT Việt - Hàn (VKU)");
        lblFooter.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblFooter.setForeground(Color.GRAY);
        mainPanel.add(lblFooter, BorderLayout.SOUTH);

        setContentPane(mainPanel);
    }

    private JLabel createMetricCard(JPanel parent, String title, String initialVal) {
        JPanel card = new JPanel(new BorderLayout(4, 4));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(60, 60, 60)),
                new EmptyBorder(8, 8, 8, 8)
        ));
        JLabel lblTitle = new JLabel(title);
        lblTitle.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblTitle.setForeground(Color.LIGHT_GRAY);

        JLabel lblVal = new JLabel(initialVal, SwingConstants.CENTER);
        lblVal.setFont(new Font("Segoe UI", Font.BOLD, 16));
        lblVal.setForeground(new Color(0, 180, 216));

        card.add(lblTitle, BorderLayout.NORTH);
        card.add(lblVal, BorderLayout.CENTER);
        parent.add(card);
        return lblVal;
    }

    private void hookServerLogs() {
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss");
        server.addLogListener((level, message) -> {
            SwingUtilities.invokeLater(() -> {
                String time = sdf.format(new Date());
                txtLog.append(String.format("[%s] [%-5s] %s%n", time, level, message));
                txtLog.setCaretPosition(txtLog.getDocument().getLength());
            });
        });
    }

    private void toggleServer() {
        btnToggle.setEnabled(false);
        new Thread(() -> {
            try {
                if (server.isRunning()) {
                    server.stop();
                    SwingUtilities.invokeLater(() -> {
                        lblStatus.setText(" ĐANG DỪNG ");
                        lblStatus.setBackground(new Color(100, 100, 100));
                        btnToggle.setText("Khởi động Server");
                        btnToggle.setBackground(new Color(34, 139, 34));
                        btnOpenWeb.setEnabled(false);
                    });
                } else {
                    server.start();
                    SwingUtilities.invokeLater(() -> {
                        lblStatus.setText(" ĐANG CHẠY ");
                        lblStatus.setBackground(new Color(40, 167, 69));
                        btnToggle.setText("Dừng Server");
                        btnToggle.setBackground(new Color(220, 53, 69));
                        btnOpenWeb.setEnabled(true);
                    });
                }
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    JOptionPane.showMessageDialog(this,
                            "Không thể khởi động Server:\n" + ex.getMessage(),
                            "Lỗi Máy chủ", JOptionPane.ERROR_MESSAGE);
                });
            } finally {
                SwingUtilities.invokeLater(() -> btnToggle.setEnabled(true));
            }
        }).start();
    }

    private void openWebDashboard() {
        try {
            String url = "http://localhost:" + server.getHttpPort() + "/dashboard.html";
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
            } else {
                JOptionPane.showMessageDialog(this, "Vui lòng mở trình duyệt và truy cập: " + url);
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Lỗi mở trình duyệt: " + e.getMessage());
        }
    }

    private void openLogFile() {
        try {
            java.io.File file = new java.io.File("server.log");
            if (file.exists() && Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(file);
            } else {
                JOptionPane.showMessageDialog(this, "Tệp nhật ký nằm tại: " + file.getAbsolutePath());
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Lỗi mở tệp log: " + e.getMessage());
        }
    }

    public void updateServerState(boolean isRunning) {
        SwingUtilities.invokeLater(() -> {
            if (isRunning) {
                lblStatus.setText(" ĐANG CHẠY ");
                lblStatus.setBackground(new Color(40, 167, 69));
                btnToggle.setText("Dừng Server");
                btnToggle.setBackground(new Color(220, 53, 69));
                btnOpenWeb.setEnabled(true);
            } else {
                lblStatus.setText(" ĐANG DỪNG ");
                lblStatus.setBackground(new Color(100, 100, 100));
                btnToggle.setText("Khởi động Server");
                btnToggle.setBackground(new Color(34, 139, 34));
                btnOpenWeb.setEnabled(false);
            }
        });
    }

    private JPanel createUsersTablePanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(new EmptyBorder(8, 4, 4, 4));

        JPanel topBar = new JPanel(new BorderLayout(8, 0));
        lblDbPathInfo = new JLabel("SQLite DB: " + server.getUserDatabaseManager().getDbPath());
        lblDbPathInfo.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblDbPathInfo.setForeground(new Color(148, 163, 184));

        JPanel btnGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton btnAddUser = new JButton("+ Thêm tài khoản");
        btnAddUser.setBackground(new Color(34, 139, 34));
        btnAddUser.setForeground(Color.WHITE);
        btnAddUser.addActionListener(e -> showAddUserDialog());

        JButton btnDeleteUser = new JButton("Xóa tài khoản");
        btnDeleteUser.setBackground(new Color(185, 28, 28));
        btnDeleteUser.setForeground(Color.WHITE);
        btnDeleteUser.addActionListener(e -> deleteSelectedUser());

        JButton btnRefreshUsers = new JButton("Làm mới");
        btnRefreshUsers.addActionListener(e -> refreshUsersTable());

        btnGroup.add(btnAddUser);
        btnGroup.add(btnDeleteUser);
        btnGroup.add(btnRefreshUsers);

        topBar.add(lblDbPathInfo, BorderLayout.WEST);
        topBar.add(btnGroup, BorderLayout.EAST);

        String[] cols = {"ID", "Tên đăng nhập", "Tên hiển thị", "Email", "Vai trò", "Ngày đăng ký", "Đăng nhập gần nhất", "Số lần ĐN"};
        usersTableModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        tblUsers = new JTable(usersTableModel);
        tblUsers.setRowHeight(26);
        tblUsers.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tblUsers.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        tblUsers.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tblUsers.getColumnModel().getColumn(0).setPreferredWidth(40);
        tblUsers.getColumnModel().getColumn(1).setPreferredWidth(110);
        tblUsers.getColumnModel().getColumn(2).setPreferredWidth(140);
        tblUsers.getColumnModel().getColumn(3).setPreferredWidth(150);
        tblUsers.getColumnModel().getColumn(4).setPreferredWidth(65);
        tblUsers.getColumnModel().getColumn(7).setPreferredWidth(70);

        JScrollPane tableScroll = new JScrollPane(tblUsers);
        panel.add(topBar, BorderLayout.NORTH);
        panel.add(tableScroll, BorderLayout.CENTER);
        return panel;
    }

    private void hookUserDatabase() {
        server.getUserDatabaseManager().addChangeListener(() ->
                SwingUtilities.invokeLater(this::refreshUsersTable));
    }

    private void refreshUsersTable() {
        List<UserAccount> users = server.getUserDatabaseManager().getAllUsers();
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss dd/MM/yyyy");
        usersTableModel.setRowCount(0);
        for (UserAccount u : users) {
            String createdStr = u.getCreatedAt() > 0 ? sdf.format(new Date(u.getCreatedAt())) : "-";
            String lastLoginStr = u.getLastLoginAt() > 0 ? sdf.format(new Date(u.getLastLoginAt())) : "Chưa đăng nhập";
            usersTableModel.addRow(new Object[]{
                    u.getId(),
                    u.getUsername(),
                    u.getDisplayName(),
                    u.getEmail(),
                    u.getRole(),
                    createdStr,
                    lastLoginStr,
                    u.getLoginCount()
            });
        }
        lblUsers.setText(String.valueOf(users.size()));
        if (centerTabs != null && centerTabs.getTabCount() > 1) {
            centerTabs.setTitleAt(1, "🗄 Tài khoản SQLite (" + users.size() + ")");
        }
    }

    private void showAddUserDialog() {
        JTextField tfUser = new JTextField();
        JPasswordField tfPass = new JPasswordField();
        JTextField tfDisplay = new JTextField();
        JTextField tfEmail = new JTextField();

        JPanel form = new JPanel(new GridLayout(4, 2, 8, 8));
        form.add(new JLabel("Tên đăng nhập:"));
        form.add(tfUser);
        form.add(new JLabel("Mật khẩu (>=4 ký tự):"));
        form.add(tfPass);
        form.add(new JLabel("Tên hiển thị:"));
        form.add(tfDisplay);
        form.add(new JLabel("Email (tùy chọn):"));
        form.add(tfEmail);

        int opt = JOptionPane.showConfirmDialog(this, form, "Thêm tài khoản vào SQLite", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (opt == JOptionPane.OK_OPTION) {
            UserDatabaseManager.AuthResult res = server.getUserDatabaseManager().register(
                    tfUser.getText(), new String(tfPass.getPassword()), tfDisplay.getText(), tfEmail.getText());
            if (res.success) {
                server.log("INFO", "[SQLite Admin] Đã tạo tài khoản mới: " + res.user.getUsername());
                JOptionPane.showMessageDialog(this, res.message, "Thành công", JOptionPane.INFORMATION_MESSAGE);
            } else {
                JOptionPane.showMessageDialog(this, res.message, "Lỗi đăng ký", JOptionPane.WARNING_MESSAGE);
            }
        }
    }

    private void deleteSelectedUser() {
        int row = tblUsers.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một tài khoản trong bảng để xóa!", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        long id = ((Number) usersTableModel.getValueAt(row, 0)).longValue();
        String username = String.valueOf(usersTableModel.getValueAt(row, 1));
        if ("admin".equalsIgnoreCase(username)) {
            JOptionPane.showMessageDialog(this, "Không thể xóa tài khoản quản trị mặc định 'admin'!", "Cảnh báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
                "Bạn có chắc chắn muốn xóa tài khoản '" + username + "' (ID=" + id + ") khỏi SQLite?",
                "Xác nhận xóa", JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            if (server.getUserDatabaseManager().deleteUser(id)) {
                server.log("INFO", "[SQLite Admin] Đã xóa tài khoản '" + username + "' (ID=" + id + ").");
            }
        }
    }

    private void startMetricsTimer() {
        metricsTimer = new Timer(1000, e -> {
            boolean running = server.isRunning();
            lblUsers.setText(String.valueOf(server.getUserDatabaseManager().getUserCount()));
            if (running) {
                if (!" ĐANG CHẠY ".equals(lblStatus.getText())) {
                    updateServerState(true);
                }
                long uptimeSec = server.getUptimeSeconds();
                lblUptime.setText(formatUptime(uptimeSec));
                lblRooms.setText(String.valueOf(server.getRoomManager().getAllRooms().size()));
                lblClients.setText(String.valueOf(server.getConnectedClientsCount()));
                lblUdpRate.setText(String.format("%.1f", server.getUdpPacketRate()));

                Runtime rt = Runtime.getRuntime();
                long used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
                lblRam.setText(used + " MB");
            } else {
                if (!" ĐANG DỪNG ".equals(lblStatus.getText())) {
                    updateServerState(false);
                }
            }
        });
        metricsTimer.start();
    }

    private String formatUptime(long seconds) {
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        if (h > 0) return String.format("%02d:%02d:%02d", h, m, s);
        return String.format("%02d:%02d", m, s);
    }
}
