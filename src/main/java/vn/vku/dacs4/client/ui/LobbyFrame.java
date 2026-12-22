package vn.vku.dacs4.client.ui;

import com.google.gson.JsonObject;
import vn.vku.dacs4.client.audio.AudioCaptureService;
import vn.vku.dacs4.client.audio.AudioPlaybackService;
import vn.vku.dacs4.client.network.TcpSignalingClient;
import vn.vku.dacs4.client.network.UdpMediaClient;
import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.model.Participant;
import vn.vku.dacs4.common.model.UserAccount;
import vn.vku.dacs4.common.protocol.JsonUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Giao diện Sảnh chờ (Lobby UI) cho ứng dụng Client Hội thảo VKU.
 * Hỗ trợ: Quét Server LAN tự động (UDP Broadcast), Thử Micro, Tạo phòng (kèm bật Phòng chờ duyệt) và Tham gia phòng.
 */
public class LobbyFrame extends JFrame {
    private JComboBox<LanguageManager.Language> cbLanguage;
    private JLabel lblLogo;
    private JLabel lblSub;
    private JPanel profileCard;
    private JLabel lblServerIp;
    private JTextField txtServerIp;
    private JButton btnScanLan;
    private JLabel lblServerPort;
    private JTextField txtServerPort;
    private JLabel lblDisplayName;
    private JTextField txtDisplayName;
    private JLabel lblCountry;
    private JComboBox<String> cbCountry;

    // Kiểm tra Micro
    private JPanel micCard;
    private AudioVisualizerBar micTestBar;
    private JButton btnTestMic;
    private AudioCaptureService testCaptureService;
    private boolean isTestingMic = false;

    // Tabs
    private JTabbedPane tabbedPane;
    private JLabel lblJoinRoomId;
    private JTextField txtJoinRoomId;
    private JLabel lblJoinPin;
    private JPasswordField txtJoinPin;
    private JButton btnJoinRoom;

    private JLabel lblCreateName;
    private JTextField txtCreateName;
    private JLabel lblCreatePin;
    private JPasswordField txtCreatePin;
    private JLabel lblMaxUsers;
    private JSpinner spinMaxUsers;
    private JCheckBox chkWaitingRoom;
    private JButton btnCreateRoom;

    private static UserAccount lastSessionUser;
    private static String lastSessionIp = "127.0.0.1";
    private static int lastSessionPort = 8080;

    private final UserAccount loggedInUser;
    private final String initialServerIp;
    private final int initialHttpPort;
    private JLabel lblAccountBadge;
    private JButton btnLogout;

    private JDialog waitingApprovalDialog;
    private LanguageManager.LanguageChangeListener langListener;

    public LobbyFrame() {
        this(lastSessionIp, lastSessionPort, lastSessionUser);
    }

    public LobbyFrame(String serverIp, int httpPort, UserAccount loggedInUser) {
        this.initialServerIp = (serverIp != null && !serverIp.isBlank()) ? serverIp : "127.0.0.1";
        this.initialHttpPort = (httpPort > 0) ? httpPort : 8080;
        this.loggedInUser = loggedInUser;
        lastSessionUser = loggedInUser;
        lastSessionIp = this.initialServerIp;
        lastSessionPort = this.initialHttpPort;
        initUI();
    }

    private void initUI() {
        setTitle("Sảnh chờ - " + Constants.APP_NAME);
        setSize(520, 680);
        setResizable(false);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel mainPanel = new JPanel();
        mainPanel.setLayout(new BoxLayout(mainPanel, BoxLayout.Y_AXIS));
        mainPanel.setBackground(new Color(15, 23, 42));
        mainPanel.setBorder(new EmptyBorder(14, 24, 18, 24));

        // 0. TÀI KHOẢN ĐÃ ĐĂNG NHẬP & CHỌN NGÔN NGỮ GIAO DIỆN Ở GÓC TRÊN CÙNG
        JPanel topLangRow = new JPanel(new BorderLayout(6, 0));
        topLangRow.setOpaque(false);

        JPanel accountLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        accountLeft.setOpaque(false);
        if (loggedInUser != null) {
            lblAccountBadge = new JLabel("👤 " + loggedInUser.getUsername());
            lblAccountBadge.setFont(new Font("Segoe UI", Font.BOLD, 12));
            lblAccountBadge.setForeground(new Color(56, 189, 248));
            btnLogout = new JButton(LanguageManager.get("lobby.logout"));
        } else {
            lblAccountBadge = new JLabel(LanguageManager.get("lobby.guest_badge"));
            lblAccountBadge.setFont(new Font("Segoe UI", Font.ITALIC, 12));
            lblAccountBadge.setForeground(new Color(148, 163, 184));
            btnLogout = new JButton(LanguageManager.get("lobby.btn_login_switch"));
        }
        btnLogout.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        btnLogout.addActionListener(e -> logoutToAuth());
        accountLeft.add(lblAccountBadge);
        accountLeft.add(btnLogout);

        JPanel langRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        langRight.setOpaque(false);
        JLabel lblLang = new JLabel("🌐 Language:");
        lblLang.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblLang.setForeground(new Color(148, 163, 184));
        cbLanguage = new JComboBox<>(LanguageManager.Language.values());
        cbLanguage.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cbLanguage.setSelectedItem(LanguageManager.getCurrentLanguage());
        cbLanguage.addActionListener(e -> {
            LanguageManager.Language selected = (LanguageManager.Language) cbLanguage.getSelectedItem();
            if (selected != null) {
                LanguageManager.setCurrentLanguage(selected);
            }
        });
        langRight.add(lblLang);
        langRight.add(cbLanguage);

        topLangRow.add(accountLeft, BorderLayout.WEST);
        topLangRow.add(langRight, BorderLayout.EAST);
        mainPanel.add(topLangRow);
        mainPanel.add(Box.createVerticalStrut(4));

        // 1. HEADER LOGO & TIÊU ĐỀ
        JPanel headerPanel = new JPanel();
        headerPanel.setLayout(new BoxLayout(headerPanel, BoxLayout.Y_AXIS));
        headerPanel.setOpaque(false);

        lblLogo = new JLabel(LanguageManager.get("lobby.title"));
        lblLogo.setFont(new Font("Segoe UI", Font.BOLD, 18));
        lblLogo.setForeground(Color.WHITE);
        lblLogo.setAlignmentX(Component.CENTER_ALIGNMENT);

        lblSub = new JLabel(LanguageManager.get("lobby.subtitle"));
        lblSub.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblSub.setForeground(new Color(148, 163, 184));
        lblSub.setAlignmentX(Component.CENTER_ALIGNMENT);

        headerPanel.add(lblLogo);
        headerPanel.add(Box.createVerticalStrut(4));
        headerPanel.add(lblSub);
        mainPanel.add(headerPanel);
        mainPanel.add(Box.createVerticalStrut(14));

        // 2. KHỐI CẤU HÌNH MÁY CHỦ + QUÉT LAN TỰ ĐỘNG
        profileCard = createSectionCard(LanguageManager.get("lobby.server_card"));
        profileCard.setLayout(new GridLayout(4, 2, 8, 8));

        lblServerIp = createLabel(LanguageManager.get("lobby.server_ip"));
        profileCard.add(lblServerIp);

        JPanel ipRow = new JPanel(new BorderLayout(4, 0));
        ipRow.setOpaque(false);
        txtServerIp = createTextField(initialServerIp);
        btnScanLan = new JButton("📡 Quét LAN");
        btnScanLan.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnScanLan.setBackground(new Color(14, 165, 233));
        btnScanLan.setForeground(Color.WHITE);
        btnScanLan.setToolTipText("Tự động dò tìm Server & Phòng họp trong mạng LAN bằng UDP Broadcast");
        btnScanLan.addActionListener(e -> openLanScanner());
        ipRow.add(txtServerIp, BorderLayout.CENTER);
        ipRow.add(btnScanLan, BorderLayout.EAST);
        profileCard.add(ipRow);

        lblServerPort = createLabel(LanguageManager.get("lobby.server_port"));
        profileCard.add(lblServerPort);
        txtServerPort = createTextField(String.valueOf(initialHttpPort));
        profileCard.add(txtServerPort);

        lblDisplayName = createLabel(LanguageManager.get("lobby.display_name"));
        profileCard.add(lblDisplayName);
        String defaultName = (loggedInUser != null && loggedInUser.getDisplayName() != null && !loggedInUser.getDisplayName().isBlank())
                ? loggedInUser.getDisplayName() : "Sinh viên VKU";
        txtDisplayName = createTextField(defaultName);
        profileCard.add(txtDisplayName);

        lblCountry = createLabel(LanguageManager.get("lobby.country"));
        profileCard.add(lblCountry);
        cbCountry = new JComboBox<>(new String[]{"VN", "US", "JP", "KR", "FR", "DE", "CN", "SG"});
        cbCountry.setSelectedItem(LanguageManager.detectSystemCountry());
        profileCard.add(cbCountry);

        mainPanel.add(profileCard);
        mainPanel.add(Box.createVerticalStrut(12));

        // 3. KHỐI THỬ NGHIỆM MICROPHONE
        micCard = createSectionCard(LanguageManager.get("lobby.mic_card"));
        micCard.setLayout(new BorderLayout(10, 0));

        micTestBar = new AudioVisualizerBar();
        btnTestMic = new JButton(LanguageManager.get("lobby.btn_test_mic"));
        btnTestMic.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnTestMic.addActionListener(e -> toggleMicTest());

        micCard.add(micTestBar, BorderLayout.CENTER);
        micCard.add(btnTestMic, BorderLayout.EAST);

        mainPanel.add(micCard);
        mainPanel.add(Box.createVerticalStrut(14));

        // 4. TABBED: THAM GIA PHÒNG & TẠO PHÒNG MỚI
        tabbedPane = new JTabbedPane();
        tabbedPane.setFont(new Font("Segoe UI", Font.BOLD, 12));

        // TAB 1: THAM GIA
        JPanel tabJoin = new JPanel(new GridLayout(3, 2, 10, 10));
        tabJoin.setBackground(new Color(30, 41, 59));
        tabJoin.setBorder(new EmptyBorder(14, 14, 14, 14));

        lblJoinRoomId = createLabel(LanguageManager.get("lobby.room_id"));
        tabJoin.add(lblJoinRoomId);
        txtJoinRoomId = createTextField("");
        tabJoin.add(txtJoinRoomId);

        lblJoinPin = createLabel(LanguageManager.get("lobby.room_pin"));
        tabJoin.add(lblJoinPin);
        txtJoinPin = new JPasswordField();
        styleInputField(txtJoinPin);
        tabJoin.add(txtJoinPin);

        btnJoinRoom = new JButton(LanguageManager.get("lobby.btn_join"));
        btnJoinRoom.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnJoinRoom.setBackground(new Color(79, 70, 229));
        btnJoinRoom.setForeground(Color.WHITE);
        btnJoinRoom.addActionListener(e -> executeJoinRoom());

        tabJoin.add(new JLabel(""));
        tabJoin.add(btnJoinRoom);
        tabbedPane.addTab(LanguageManager.get("lobby.tab_join"), tabJoin);

        // TAB 2: TẠO PHÒNG MỚI
        JPanel tabCreate = new JPanel(new GridLayout(5, 2, 10, 8));
        tabCreate.setBackground(new Color(30, 41, 59));
        tabCreate.setBorder(new EmptyBorder(12, 14, 12, 14));

        lblCreateName = createLabel(LanguageManager.get("lobby.room_name"));
        tabCreate.add(lblCreateName);
        txtCreateName = createTextField("Hội thảo VKU");
        tabCreate.add(txtCreateName);

        lblCreatePin = createLabel(LanguageManager.get("lobby.room_pin"));
        tabCreate.add(lblCreatePin);
        txtCreatePin = new JPasswordField();
        styleInputField(txtCreatePin);
        tabCreate.add(txtCreatePin);

        lblMaxUsers = createLabel(LanguageManager.get("lobby.max_users"));
        tabCreate.add(lblMaxUsers);
        spinMaxUsers = new JSpinner(new SpinnerNumberModel(20, 2, 50, 1));
        tabCreate.add(spinMaxUsers);

        tabCreate.add(createLabel("Phòng chờ duyệt:"));
        chkWaitingRoom = new JCheckBox("Bật (Duyệt người mới)");
        chkWaitingRoom.setOpaque(false);
        chkWaitingRoom.setForeground(new Color(245, 158, 11));
        chkWaitingRoom.setFont(new Font("Segoe UI", Font.BOLD, 11));
        tabCreate.add(chkWaitingRoom);

        btnCreateRoom = new JButton(LanguageManager.get("lobby.btn_create"));
        btnCreateRoom.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnCreateRoom.setBackground(new Color(34, 197, 94));
        btnCreateRoom.setForeground(Color.WHITE);
        btnCreateRoom.addActionListener(e -> executeCreateRoom());

        tabCreate.add(new JLabel(""));
        tabCreate.add(btnCreateRoom);
        tabbedPane.addTab(LanguageManager.get("lobby.tab_create"), tabCreate);

        mainPanel.add(tabbedPane);
        setContentPane(mainPanel);

        langListener = newLang -> updateUiTexts();
        LanguageManager.addListener(langListener);
    }

    private void logoutToAuth() {
        stopMicTest();
        String ip = txtServerIp.getText().trim();
        String port = txtServerPort.getText().trim();
        lastSessionUser = null;
        if (langListener != null) {
            LanguageManager.removeListener(langListener);
        }
        dispose();
        new AuthFrame(ip, port).setVisible(true);
    }

    private void openLanScanner() {
        LanDiscoveryDialog dialog = new LanDiscoveryDialog(this, (ip, httpPort, roomId) -> {
            txtServerIp.setText(ip);
            txtServerPort.setText(String.valueOf(httpPort));
            if (roomId != null && !roomId.isBlank()) {
                txtJoinRoomId.setText(roomId);
                tabbedPane.setSelectedIndex(0);
            }
        });
        dialog.setVisible(true);
    }

    private void updateUiTexts() {
        setTitle(LanguageManager.get("lobby.title") + " - " + Constants.APP_NAME);
        lblLogo.setText(LanguageManager.get("lobby.title"));
        lblSub.setText(LanguageManager.get("lobby.subtitle"));

        profileCard.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(51, 65, 85)),
                LanguageManager.get("lobby.server_card"), 0, 0, new Font("Segoe UI", Font.BOLD, 12), new Color(148, 163, 184)
        ));
        micCard.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(51, 65, 85)),
                LanguageManager.get("lobby.mic_card"), 0, 0, new Font("Segoe UI", Font.BOLD, 12), new Color(148, 163, 184)
        ));

        lblServerIp.setText(LanguageManager.get("lobby.server_ip"));
        lblServerPort.setText(LanguageManager.get("lobby.server_port"));
        lblDisplayName.setText(LanguageManager.get("lobby.display_name"));
        lblCountry.setText(LanguageManager.get("lobby.country"));

        btnTestMic.setText(LanguageManager.get(isTestingMic ? "lobby.btn_stop_test" : "lobby.btn_test_mic"));

        tabbedPane.setTitleAt(0, LanguageManager.get("lobby.tab_join"));
        tabbedPane.setTitleAt(1, LanguageManager.get("lobby.tab_create"));

        lblJoinRoomId.setText(LanguageManager.get("lobby.room_id"));
        lblJoinPin.setText(LanguageManager.get("lobby.room_pin"));
        btnJoinRoom.setText(LanguageManager.get("lobby.btn_join"));

        lblCreateName.setText(LanguageManager.get("lobby.room_name"));
        lblCreatePin.setText(LanguageManager.get("lobby.room_pin"));
        lblMaxUsers.setText(LanguageManager.get("lobby.max_users"));
        btnCreateRoom.setText(LanguageManager.get("lobby.btn_create"));

        if (btnLogout != null) {
            btnLogout.setText(LanguageManager.get(loggedInUser != null ? "lobby.logout" : "lobby.btn_login_switch"));
        }
        if (lblAccountBadge != null && loggedInUser == null) {
            lblAccountBadge.setText(LanguageManager.get("lobby.guest_badge"));
        }
        if (cbLanguage.getSelectedItem() != LanguageManager.getCurrentLanguage()) {
            cbLanguage.setSelectedItem(LanguageManager.getCurrentLanguage());
        }
    }

    private JPanel createSectionCard(String title) {
        JPanel panel = new JPanel();
        panel.setBackground(new Color(30, 41, 59));
        panel.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(51, 65, 85)),
                title, 0, 0, new Font("Segoe UI", Font.BOLD, 12), new Color(148, 163, 184)
        ));
        return panel;
    }

    private JLabel createLabel(String text) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lbl.setForeground(new Color(226, 232, 240));
        return lbl;
    }

    private JTextField createTextField(String initial) {
        JTextField tf = new JTextField(initial);
        styleInputField(tf);
        return tf;
    }

    private void styleInputField(JTextField tf) {
        tf.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        tf.setBackground(new Color(15, 23, 42));
        tf.setForeground(Color.WHITE);
        tf.setCaretColor(Color.WHITE);
        tf.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(71, 85, 105)),
                new EmptyBorder(4, 6, 4, 6)
        ));
    }

    private void toggleMicTest() {
        if (!isTestingMic) {
            testCaptureService = new AudioCaptureService(new AudioCaptureService.AudioDataListener() {
                @Override
                public void onAudioChunk(byte[] audioData, long sequenceNumber) {}

                @Override
                public void onAudioLevel(int levelPercent) {
                    SwingUtilities.invokeLater(() -> micTestBar.setLevel(levelPercent));
                }
            });

            boolean started = testCaptureService.start();
            if (started) {
                isTestingMic = true;
                btnTestMic.setText(LanguageManager.get("lobby.btn_stop_test"));
                btnTestMic.setBackground(new Color(239, 68, 68));
                btnTestMic.setForeground(Color.WHITE);
            } else {
                JOptionPane.showMessageDialog(this, "Không thể kích hoạt Microphone trên máy!", "Cảnh báo", JOptionPane.WARNING_MESSAGE);
            }
        } else {
            stopMicTest();
        }
    }

    private void stopMicTest() {
        if (testCaptureService != null) {
            testCaptureService.stop();
            testCaptureService = null;
        }
        isTestingMic = false;
        micTestBar.setLevel(0);
        btnTestMic.setText(LanguageManager.get("lobby.btn_test_mic"));
        btnTestMic.setBackground(null);
        btnTestMic.setForeground(null);
    }

    private void executeJoinRoom() {
        String serverIp = txtServerIp.getText().trim();
        String portStr = txtServerPort.getText().trim();
        String displayName = txtDisplayName.getText().trim();
        String roomId = txtJoinRoomId.getText().trim().toUpperCase();
        String pin = new String(txtJoinPin.getPassword()).trim();
        String country = (String) cbCountry.getSelectedItem();

        if (serverIp.isEmpty() || displayName.isEmpty() || roomId.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập đầy đủ Máy chủ IP, Tên của bạn và Mã phòng!", "Lỗi nhập liệu", JOptionPane.WARNING_MESSAGE);
            return;
        }

        btnJoinRoom.setEnabled(false);
        stopMicTest();

        new Thread(() -> {
            try {
                int httpPort = Integer.parseInt(portStr);
                String urlStr = "http://" + serverIp + ":" + httpPort + "/api/rooms/join";

                JsonObject reqBody = new JsonObject();
                reqBody.addProperty("roomId", roomId);
                reqBody.addProperty("displayName", displayName);
                reqBody.addProperty("roomPin", pin);

                JsonObject resObj = postJson(urlStr, reqBody);
                if (resObj == null || !resObj.has("success") || !resObj.get("success").getAsBoolean()) {
                    String err = (resObj != null && resObj.has("error")) ? resObj.get("error").getAsString() : "Lỗi xác thực phòng!";
                    throw new Exception(err);
                }

                String token = resObj.get("token").getAsString();
                String roomName = resObj.get("roomName").getAsString();
                int tcpPort = resObj.get("tcpPort").getAsInt();
                int udpPort = resObj.get("udpPort").getAsInt();

                launchConferenceSession(serverIp, httpPort, tcpPort, udpPort, roomId, roomName, token, displayName, country);
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    btnJoinRoom.setEnabled(true);
                    JOptionPane.showMessageDialog(this, "Không thể vào phòng:\n" + ex.getMessage(), "Lỗi Tham Gia", JOptionPane.ERROR_MESSAGE);
                });
            }
        }).start();
    }

    private void executeCreateRoom() {
        String serverIp = txtServerIp.getText().trim();
        String portStr = txtServerPort.getText().trim();
        String displayName = txtDisplayName.getText().trim();
        String roomName = txtCreateName.getText().trim();
        String pin = new String(txtCreatePin.getPassword()).trim();
        int maxUsers = (Integer) spinMaxUsers.getValue();
        boolean waitingRoom = chkWaitingRoom.isSelected();
        String country = (String) cbCountry.getSelectedItem();

        if (serverIp.isEmpty() || displayName.isEmpty() || roomName.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập đầy đủ Tên phòng và Tên hiển thị của bạn!", "Lỗi nhập liệu", JOptionPane.WARNING_MESSAGE);
            return;
        }

        btnCreateRoom.setEnabled(false);
        stopMicTest();

        new Thread(() -> {
            try {
                int httpPort = Integer.parseInt(portStr);
                String urlStr = "http://" + serverIp + ":" + httpPort + "/api/rooms/create";

                JsonObject reqBody = new JsonObject();
                reqBody.addProperty("roomName", roomName);
                reqBody.addProperty("roomPin", pin);
                reqBody.addProperty("maxParticipants", maxUsers);
                reqBody.addProperty("waitingRoomEnabled", waitingRoom);
                reqBody.addProperty("hostName", displayName);

                JsonObject resObj = postJson(urlStr, reqBody);
                if (resObj == null || !resObj.has("success") || !resObj.get("success").getAsBoolean()) {
                    String err = (resObj != null && resObj.has("error")) ? resObj.get("error").getAsString() : "Lỗi tạo phòng!";
                    throw new Exception(err);
                }

                String roomId = resObj.get("roomId").getAsString();
                String token = resObj.get("token").getAsString();
                int tcpPort = resObj.get("tcpPort").getAsInt();
                int udpPort = resObj.get("udpPort").getAsInt();

                launchConferenceSession(serverIp, httpPort, tcpPort, udpPort, roomId, roomName, token, displayName, country);
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    btnCreateRoom.setEnabled(true);
                    JOptionPane.showMessageDialog(this, "Không thể tạo phòng:\n" + ex.getMessage(), "Lỗi Tạo Phòng", JOptionPane.ERROR_MESSAGE);
                });
            }
        }).start();
    }

    private void launchConferenceSession(String serverIp, int httpPort, int tcpPort, int udpPort,
                                         String roomId, String roomName, String token,
                                         String displayName, String country) throws Exception {

        AudioPlaybackService playbackService = new AudioPlaybackService();
        playbackService.start();

        UdpMediaClient udpClient = new UdpMediaClient(serverIp, udpPort, playbackService::feedAudioPacket);
        boolean udpStarted = udpClient.start();
        if (!udpStarted) {
            playbackService.stop();
            throw new Exception("Không thể mở cổng Socket UDP cục bộ!");
        }

        int localUdpPort = udpClient.getLocalPort();
        TcpSignalingClient tcpClient = new TcpSignalingClient(serverIp, tcpPort);

        AtomicReference<RoomFrame> roomFrameRef = new AtomicReference<>();
        AudioCaptureService captureService = new AudioCaptureService(new AudioCaptureService.AudioDataListener() {
            @Override
            public void onAudioChunk(byte[] audioData, long sequenceNumber) {
                String uid = tcpClient.getUserId();
                if (uid != null) {
                    udpClient.sendAudioChunk(roomId, uid, audioData, sequenceNumber);
                }
            }

            @Override
            public void onAudioLevel(int levelPercent) {
                RoomFrame rf = roomFrameRef.get();
                if (rf != null) {
                    rf.updateAudioLevel(levelPercent);
                }
            }
        });

        TcpSignalingClient.SignalingListener joinListener = new TcpSignalingClient.SignalingListener() {
            @Override
            public void onWaitingRoomStatus(String rName, String message) {
                SwingUtilities.invokeLater(() -> showWaitingDialog(rName, message, () -> {
                    tcpClient.disconnect("Hủy chờ duyệt");
                    udpClient.stop();
                    playbackService.stop();
                    btnJoinRoom.setEnabled(true);
                    btnCreateRoom.setEnabled(true);
                }));
            }

            @Override
            public void onJoinSuccess(String userId, boolean isHostResult, String roomNameResult, List<Participant> participants) {
                tcpClient.removeListener(this);
                captureService.start();

                SwingUtilities.invokeLater(() -> {
                    closeWaitingDialog();
                    RoomFrame roomFrame = new RoomFrame(
                            serverIp, httpPort, roomId, roomNameResult, userId, displayName, country, isHostResult,
                            tcpClient, udpClient, captureService, playbackService, participants
                    );
                    roomFrameRef.set(roomFrame);

                    if (langListener != null) {
                        LanguageManager.removeListener(langListener);
                    }
                    dispose();
                    roomFrame.setVisible(true);
                });
            }

            @Override
            public void onJoinRejected(String reason) {
                tcpClient.removeListener(this);
                udpClient.stop();
                playbackService.stop();
                SwingUtilities.invokeLater(() -> {
                    closeWaitingDialog();
                    btnJoinRoom.setEnabled(true);
                    btnCreateRoom.setEnabled(true);
                    JOptionPane.showMessageDialog(LobbyFrame.this, reason, "Bị từ chối", JOptionPane.ERROR_MESSAGE);
                });
            }

            @Override public void onUserJoined(Participant p) {}
            @Override public void onUserLeft(Participant p) {}
            @Override public void onChatMessage(vn.vku.dacs4.common.model.ChatMessage m) {}
            @Override public void onStateChange(Participant p) {}
            @Override public void onFileShared(String fn, long fs, String du, String up) {}
            @Override public void onScreenFrameReceived(String b64) {}
            @Override public void onPingUpdated(long rtt) {}
            @Override public void onKicked(String r) {}
            @Override public void onDisconnected(String r) {
                SwingUtilities.invokeLater(() -> {
                    closeWaitingDialog();
                    btnJoinRoom.setEnabled(true);
                    btnCreateRoom.setEnabled(true);
                });
            }
        };

        tcpClient.addListener(joinListener);
        tcpClient.connectAndJoin(roomId, token, displayName, localUdpPort, country);
    }

    private void showWaitingDialog(String roomName, String message, Runnable onCancel) {
        closeWaitingDialog();
        waitingApprovalDialog = new JDialog(this, "⏳ Phòng chờ duyệt (Waiting Room)", false);
        waitingApprovalDialog.setSize(420, 180);
        waitingApprovalDialog.setLocationRelativeTo(this);
        waitingApprovalDialog.setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(new Color(15, 23, 42));
        panel.setBorder(new EmptyBorder(18, 20, 16, 20));

        JLabel lbl1 = new JLabel("⏳ Đang đợi Chủ tọa duyệt vào phòng: " + roomName);
        lbl1.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lbl1.setForeground(new Color(245, 158, 11));
        lbl1.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lbl2 = new JLabel(message);
        lbl2.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lbl2.setForeground(Color.LIGHT_GRAY);
        lbl2.setAlignmentX(Component.CENTER_ALIGNMENT);

        JProgressBar bar = new JProgressBar();
        bar.setIndeterminate(true);
        bar.setMaximumSize(new Dimension(340, 14));

        JButton btnCancel = new JButton("Hủy yêu cầu");
        btnCancel.setAlignmentX(Component.CENTER_ALIGNMENT);
        btnCancel.addActionListener(e -> {
            closeWaitingDialog();
            onCancel.run();
        });

        panel.add(lbl1);
        panel.add(Box.createVerticalStrut(8));
        panel.add(lbl2);
        panel.add(Box.createVerticalStrut(12));
        panel.add(bar);
        panel.add(Box.createVerticalStrut(14));
        panel.add(btnCancel);

        waitingApprovalDialog.setContentPane(panel);
        waitingApprovalDialog.setVisible(true);
    }

    private void closeWaitingDialog() {
        if (waitingApprovalDialog != null) {
            waitingApprovalDialog.dispose();
            waitingApprovalDialog = null;
        }
    }

    private JsonObject postJson(String urlString, JsonObject body) throws Exception {
        URL url = URI.create(urlString).toURL();
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Accept", "application/json");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(5000);
        conn.setDoOutput(true);

        byte[] input = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(input, 0, input.length);
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        if (is == null) return null;

        String resStr = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        return JsonUtils.fromJson(resStr, JsonObject.class);
    }
}
