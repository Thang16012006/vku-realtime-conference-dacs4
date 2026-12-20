package vn.vku.dacs4.client.ui;

import vn.vku.dacs4.client.audio.AudioCaptureService;
import vn.vku.dacs4.client.audio.AudioPlaybackService;
import vn.vku.dacs4.client.network.TcpSignalingClient;
import vn.vku.dacs4.client.network.TranslatorService;
import vn.vku.dacs4.client.network.UdpMediaClient;
import vn.vku.dacs4.client.video.WebcamCaptureService;
import vn.vku.dacs4.common.model.ChatMessage;
import vn.vku.dacs4.common.model.Participant;
import vn.vku.dacs4.common.model.PollData;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Cửa sổ Không gian Phòng hội thảo trực tuyến chính (Conference Room Frame).
 * Tích hợp đầy đủ: Âm thanh UDP, Báo hiệu TCP, Biểu đồ QoS Realtime, Ghi âm Server (.wav),
 * Phòng chờ duyệt (Waiting Room), Bình chọn trực tiếp (Live Poll), Truyền tệp Chunking 64KB + SHA-256 và Chia sẻ màn hình.
 */
public class RoomFrame extends JFrame implements TcpSignalingClient.SignalingListener {
    private final String serverHost;
    private final int httpPort;
    private final String roomId;
    private final String roomName;
    private final String selfUserId;
    private final String displayName;
    private final String countryCode;
    private final boolean isHost;

    private final TcpSignalingClient tcpClient;
    private final UdpMediaClient udpClient;
    private final AudioCaptureService captureService;
    private final AudioPlaybackService playbackService;

    private final Map<String, Participant> participantMap = new ConcurrentHashMap<>();
    private final Map<String, ParticipantCard> cardMap = new ConcurrentHashMap<>();

    // Top bar UI
    private JPanel gridParticipants;
    private JLabel lblRoomInfo;
    private JLabel lblRoomIdTag;
    private JLabel lblRecBadge;
    private JButton btnCopy;
    private JLabel lblMemberCount;
    private JLabel lblPing;
    private JComboBox<LanguageManager.Language> cbAppLang;

    // Chat UI
    private JLabel lblChatTitle;
    private JCheckBox chkAutoTranslate;
    private JLabel lblTargetLang;
    private JComboBox<LanguageManager.TargetLanguageOption> cbTargetLang;
    private JTextPane txtChatHistory;
    private JTextField txtChatInput;
    private JButton btnAttach;
    private JButton btnSend;

    // Toolbar UI
    private JButton btnMicToggle;
    private JButton btnCamToggle;
    private volatile boolean isCamActive = false;
    private final WebcamCaptureService webcamService = new WebcamCaptureService();
    private final ExecutorService videoDecodePool = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Video-Decode-Thread");
        t.setDaemon(true);
        return t;
    });
    private JButton btnScreenShare;
    private JButton btnPoll;
    private JButton btnQos;
    private JButton btnRecord;
    private JButton btnWaitingRoom;
    private AudioVisualizerBar visualizerBar;
    private JLabel lblVol;
    private JButton btnMuteAll;
    private JButton btnLeave;
    private LanguageManager.LanguageChangeListener langListener;

    // Trạng thái nâng cao
    private javax.swing.Timer pingTimer;
    private javax.swing.Timer recDurationTimer;
    private long recStartMs = 0;
    private boolean isRecordingActive = false;
    private boolean waitingRoomEnabled = false;
    private final AtomicBoolean isScreenSharing = new AtomicBoolean(false);
    private Thread screenShareThread;
    private ScreenShareDialog screenShareDialog;
    private QosMonitorDialog qosMonitorDialog;
    private PollDialog pollDialog;
    private WaitingRoomDialog waitingRoomDialog;

    public RoomFrame(String serverHost, int httpPort, String roomId, String roomName,
                     String selfUserId, String displayName, String countryCode, boolean isHost,
                     TcpSignalingClient tcpClient, UdpMediaClient udpClient,
                     AudioCaptureService captureService, AudioPlaybackService playbackService,
                     List<Participant> initialParticipants) {
        this.serverHost = serverHost;
        this.httpPort = httpPort;
        this.roomId = roomId;
        this.roomName = roomName;
        this.selfUserId = selfUserId;
        this.displayName = displayName;
        this.countryCode = countryCode;
        this.isHost = isHost;

        this.tcpClient = tcpClient;
        this.udpClient = udpClient;
        this.captureService = captureService;
        this.playbackService = playbackService;
        this.waitingRoomEnabled = tcpClient.isInitialWaitingRoomEnabled();
        this.isRecordingActive = tcpClient.isInitialRecordingState();

        this.tcpClient.addListener(this);

        initUI();

        if (initialParticipants != null) {
            for (Participant p : initialParticipants) {
                addParticipant(p);
            }
        }

        if (isRecordingActive) {
            applyRecordingUi(true);
        }

        startPingTimer();
    }

    private void initUI() {
        setTitle("Phòng họp: " + roomName + " (" + roomId + ") - VKU Conference");
        setSize(1160, 720);
        setMinimumSize(new Dimension(940, 600));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                leaveRoom();
            }
        });

        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(new Color(15, 23, 42));

        root.add(createTopBar(), BorderLayout.NORTH);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        splitPane.setResizeWeight(0.68);
        splitPane.setDividerSize(4);
        splitPane.setBorder(null);

        gridParticipants = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 14));
        gridParticipants.setBackground(new Color(15, 23, 42));
        JScrollPane scrollParticipants = new JScrollPane(gridParticipants);
        scrollParticipants.setBorder(null);
        scrollParticipants.setBackground(new Color(15, 23, 42));
        scrollParticipants.getVerticalScrollBar().setUnitIncrement(16);

        splitPane.setLeftComponent(scrollParticipants);
        splitPane.setRightComponent(createChatPanel());
        root.add(splitPane, BorderLayout.CENTER);

        root.add(createBottomToolbar(), BorderLayout.SOUTH);

        setContentPane(root);

        langListener = newLang -> updateUiTexts();
        LanguageManager.addListener(langListener);

        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_SPACE) {
                if (!txtChatInput.isFocusOwner() && isActive()) {
                    toggleMic();
                    return true;
                }
            }
            return false;
        });
    }

    private JPanel createTopBar() {
        JPanel topBar = new JPanel(new BorderLayout(10, 0));
        topBar.setBackground(new Color(30, 41, 59));
        topBar.setBorder(new EmptyBorder(10, 16, 10, 16));

        JPanel leftBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftBox.setOpaque(false);

        lblRoomInfo = new JLabel(roomName);
        lblRoomInfo.setFont(new Font("Segoe UI", Font.BOLD, 16));
        lblRoomInfo.setForeground(Color.WHITE);

        lblRoomIdTag = new JLabel(LanguageManager.get("room.id_tag") + " " + roomId);
        lblRoomIdTag.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblRoomIdTag.setForeground(new Color(56, 189, 248));
        lblRoomIdTag.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(56, 189, 248), 1, true),
                new EmptyBorder(2, 6, 2, 6)
        ));

        btnCopy = new JButton(LanguageManager.get("room.btn_copy"));
        btnCopy.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        btnCopy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(roomId), null);
            JOptionPane.showMessageDialog(this, LanguageManager.get("room.copied_msg"), "Thông báo", JOptionPane.INFORMATION_MESSAGE);
        });

        lblRecBadge = new JLabel("● REC 00:00");
        lblRecBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblRecBadge.setOpaque(true);
        lblRecBadge.setBackground(new Color(220, 38, 38));
        lblRecBadge.setForeground(Color.WHITE);
        lblRecBadge.setBorder(new EmptyBorder(3, 8, 3, 8));
        lblRecBadge.setVisible(false);

        leftBox.add(lblRoomInfo);
        leftBox.add(lblRoomIdTag);
        leftBox.add(btnCopy);
        leftBox.add(lblRecBadge);

        JPanel rightBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBox.setOpaque(false);

        lblPing = new JLabel("🟢 -- ms");
        lblPing.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblPing.setForeground(new Color(34, 197, 94));
        lblPing.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        lblPing.setToolTipText("Nhấn để mở Biểu đồ QoS Mạng thời gian thực");
        lblPing.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { openQosMonitor(); }
        });

        lblMemberCount = new JLabel(LanguageManager.get("room.member_count") + "1");
        lblMemberCount.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblMemberCount.setForeground(new Color(148, 163, 184));

        JLabel lblMyCountry = new JLabel(LanguageManager.getCountryEmoji(countryCode));
        lblMyCountry.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblMyCountry.setForeground(Color.LIGHT_GRAY);

        cbAppLang = new JComboBox<>(LanguageManager.Language.values());
        cbAppLang.setSelectedItem(LanguageManager.getCurrentLanguage());
        cbAppLang.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cbAppLang.addActionListener(e -> {
            LanguageManager.Language selected = (LanguageManager.Language) cbAppLang.getSelectedItem();
            if (selected != null) {
                LanguageManager.setCurrentLanguage(selected);
            }
        });

        rightBox.add(lblPing);
        rightBox.add(lblMyCountry);
        rightBox.add(lblMemberCount);
        rightBox.add(cbAppLang);

        topBar.add(leftBox, BorderLayout.WEST);
        topBar.add(rightBox, BorderLayout.EAST);
        return topBar;
    }

    private JPanel createChatPanel() {
        JPanel chatPanel = new JPanel(new BorderLayout(0, 8));
        chatPanel.setBackground(new Color(24, 32, 47));
        chatPanel.setBorder(new EmptyBorder(12, 12, 12, 12));

        JPanel chatHeader = new JPanel();
        chatHeader.setLayout(new BoxLayout(chatHeader, BoxLayout.Y_AXIS));
        chatHeader.setOpaque(false);

        JPanel headerRow1 = new JPanel(new BorderLayout());
        headerRow1.setOpaque(false);
        lblChatTitle = new JLabel(LanguageManager.get("room.chat_title"));
        lblChatTitle.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblChatTitle.setForeground(Color.WHITE);

        chkAutoTranslate = new JCheckBox(LanguageManager.get("room.auto_translate"));
        chkAutoTranslate.setOpaque(false);
        chkAutoTranslate.setForeground(new Color(56, 189, 248));
        chkAutoTranslate.setFont(new Font("Segoe UI", Font.BOLD, 11));
        chkAutoTranslate.setSelected(true);

        headerRow1.add(lblChatTitle, BorderLayout.WEST);
        headerRow1.add(chkAutoTranslate, BorderLayout.EAST);
        chatHeader.add(headerRow1);

        JPanel headerRow2 = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        headerRow2.setOpaque(false);

        lblTargetLang = new JLabel(LanguageManager.get("room.target_lang_label"));
        lblTargetLang.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblTargetLang.setForeground(new Color(148, 163, 184));

        cbTargetLang = new JComboBox<>(LanguageManager.SUPPORTED_TARGET_LANGUAGES.toArray(new LanguageManager.TargetLanguageOption[0]));
        cbTargetLang.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        for (int i = 0; i < cbTargetLang.getItemCount(); i++) {
            if (cbTargetLang.getItemAt(i).getCode().equalsIgnoreCase(LanguageManager.getTargetLanguageCode())) {
                cbTargetLang.setSelectedIndex(i);
                break;
            }
        }
        cbTargetLang.addActionListener(e -> {
            LanguageManager.TargetLanguageOption opt = (LanguageManager.TargetLanguageOption) cbTargetLang.getSelectedItem();
            if (opt != null) {
                LanguageManager.setTargetLanguageCode(opt.getCode());
            }
        });

        headerRow2.add(lblTargetLang);
        headerRow2.add(cbTargetLang);
        chatHeader.add(headerRow2);

        chatPanel.add(chatHeader, BorderLayout.NORTH);

        txtChatHistory = new JTextPane();
        txtChatHistory.setEditable(false);
        txtChatHistory.setBackground(new Color(15, 23, 42));
        txtChatHistory.setForeground(new Color(226, 232, 240));
        txtChatHistory.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtChatHistory.setBorder(new EmptyBorder(8, 8, 8, 8));

        JScrollPane scrollChat = new JScrollPane(txtChatHistory);
        scrollChat.setBorder(BorderFactory.createLineBorder(new Color(51, 65, 85)));
        chatPanel.add(scrollChat, BorderLayout.CENTER);

        JPanel inputPanel = new JPanel(new BorderLayout(6, 0));
        inputPanel.setOpaque(false);

        btnAttach = new JButton("📎");
        btnAttach.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnAttach.setToolTipText("Gửi tệp tin phân mảnh 64KB + Progress Bar + Kiểm tra SHA-256");
        btnAttach.addActionListener(e -> chooseAndUploadFile());

        txtChatInput = new JTextField();
        txtChatInput.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtChatInput.setBackground(new Color(30, 41, 59));
        txtChatInput.setForeground(Color.WHITE);
        txtChatInput.setCaretColor(Color.WHITE);
        txtChatInput.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(71, 85, 105)),
                new EmptyBorder(8, 10, 8, 10)
        ));
        txtChatInput.addActionListener(e -> sendChat());

        btnSend = new JButton(LanguageManager.get("room.btn_send"));
        btnSend.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnSend.setBackground(new Color(79, 70, 229));
        btnSend.setForeground(Color.WHITE);
        btnSend.addActionListener(e -> sendChat());

        JPanel inputRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        inputRight.setOpaque(false);
        inputRight.add(btnAttach);
        inputRight.add(btnSend);

        inputPanel.add(txtChatInput, BorderLayout.CENTER);
        inputPanel.add(inputRight, BorderLayout.EAST);
        chatPanel.add(inputPanel, BorderLayout.SOUTH);

        return chatPanel;
    }

    private JPanel createBottomToolbar() {
        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.setBackground(new Color(30, 41, 59));
        toolbar.setBorder(new EmptyBorder(10, 14, 10, 14));

        // Trái: Mic, Cam & Visualizer
        JPanel leftTool = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftTool.setOpaque(false);

        btnMicToggle = new JButton(LanguageManager.get("room.mic_on"));
        btnMicToggle.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnMicToggle.setBackground(new Color(34, 197, 94));
        btnMicToggle.setForeground(Color.WHITE);
        btnMicToggle.addActionListener(e -> toggleMic());

        btnCamToggle = new JButton(LanguageManager.get("room.cam_off"));
        btnCamToggle.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnCamToggle.setBackground(new Color(71, 85, 105));
        btnCamToggle.setForeground(Color.WHITE);
        btnCamToggle.addActionListener(e -> toggleCam());

        visualizerBar = new AudioVisualizerBar();
        visualizerBar.setPreferredSize(new Dimension(90, 24));

        leftTool.add(btnMicToggle);
        leftTool.add(btnCamToggle);
        leftTool.add(visualizerBar);

        // Giữa: Trình chiếu, Bình chọn, QoS, Ghi âm, Phòng chờ, Loa
        JPanel centerTool = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 0));
        centerTool.setOpaque(false);

        btnScreenShare = new JButton(LanguageManager.get("room.screen_share"));
        btnScreenShare.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnScreenShare.setBackground(new Color(51, 65, 85));
        btnScreenShare.setForeground(Color.WHITE);
        btnScreenShare.addActionListener(e -> toggleScreenShare());
        centerTool.add(btnScreenShare);

        btnPoll = new JButton("📊 Bình chọn");
        btnPoll.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnPoll.setBackground(new Color(79, 70, 229));
        btnPoll.setForeground(Color.WHITE);
        btnPoll.setToolTipText("Mở Bình chọn trực tiếp thời gian thực (Live Poll)");
        btnPoll.addActionListener(e -> openPollDialog());
        centerTool.add(btnPoll);

        btnQos = new JButton("📈 QoS");
        btnQos.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnQos.setBackground(new Color(14, 116, 144));
        btnQos.setForeground(Color.WHITE);
        btnQos.setToolTipText("Mở Biểu đồ Giám sát Chất lượng Mạng (Ping, Jitter, Loss, Băng thông)");
        btnQos.addActionListener(e -> openQosMonitor());
        centerTool.add(btnQos);

        if (isHost) {
            btnRecord = new JButton("⏺ Ghi âm");
            btnRecord.setFont(new Font("Segoe UI", Font.BOLD, 11));
            btnRecord.setBackground(new Color(153, 27, 27));
            btnRecord.setForeground(Color.WHITE);
            btnRecord.setToolTipText("Ghi âm cuộc họp phía Server (Trộn PCM đa người -> .wav)");
            btnRecord.addActionListener(e -> toggleRecording());
            centerTool.add(btnRecord);

            btnWaitingRoom = new JButton("⏳ Phòng chờ (0)");
            btnWaitingRoom.setFont(new Font("Segoe UI", Font.BOLD, 11));
            btnWaitingRoom.setBackground(waitingRoomEnabled ? new Color(217, 119, 6) : new Color(51, 65, 85));
            btnWaitingRoom.setForeground(Color.WHITE);
            btnWaitingRoom.setToolTipText("Quản lý Phòng chờ & Duyệt người mới vào phòng");
            btnWaitingRoom.addActionListener(e -> openWaitingRoomDialog());
            centerTool.add(btnWaitingRoom);

            btnMuteAll = new JButton(LanguageManager.get("room.mute_all"));
            btnMuteAll.setFont(new Font("Segoe UI", Font.BOLD, 11));
            btnMuteAll.setBackground(new Color(180, 83, 9));
            btnMuteAll.setForeground(Color.WHITE);
            btnMuteAll.addActionListener(e -> tcpClient.sendHostMuteAll());
            centerTool.add(btnMuteAll);
        }

        lblVol = new JLabel(LanguageManager.get("room.volume"));
        lblVol.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblVol.setForeground(Color.LIGHT_GRAY);

        JSlider sliderVol = new JSlider(0, 150, 100);
        sliderVol.setOpaque(false);
        sliderVol.setPreferredSize(new Dimension(65, 24));
        sliderVol.addChangeListener(e -> playbackService.setVolume(sliderVol.getValue()));

        centerTool.add(lblVol);
        centerTool.add(sliderVol);

        // Phải: Rời phòng
        JPanel rightTool = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightTool.setOpaque(false);

        btnLeave = new JButton(LanguageManager.get("room.btn_leave"));
        btnLeave.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnLeave.setBackground(new Color(220, 38, 38));
        btnLeave.setForeground(Color.WHITE);
        btnLeave.addActionListener(e -> leaveRoom());
        rightTool.add(btnLeave);

        toolbar.add(leftTool, BorderLayout.WEST);
        toolbar.add(centerTool, BorderLayout.CENTER);
        toolbar.add(rightTool, BorderLayout.EAST);
        return toolbar;
    }

    private void openQosMonitor() {
        if (qosMonitorDialog == null) {
            qosMonitorDialog = new QosMonitorDialog(this, tcpClient, udpClient, playbackService.getJitterBuffer());
        }
        qosMonitorDialog.setVisible(true);
        qosMonitorDialog.toFront();
    }

    private void openPollDialog() {
        if (pollDialog == null) {
            pollDialog = new PollDialog(this, tcpClient, selfUserId, isHost);
        }
        pollDialog.setVisible(true);
        pollDialog.toFront();
    }

    private void openWaitingRoomDialog() {
        if (waitingRoomDialog == null) {
            waitingRoomDialog = new WaitingRoomDialog(this, tcpClient, waitingRoomEnabled);
        }
        waitingRoomDialog.setVisible(true);
        waitingRoomDialog.toFront();
    }

    private void toggleRecording() {
        if (!isRecordingActive) {
            tcpClient.sendStartRecording();
        } else {
            tcpClient.sendStopRecording();
        }
    }

    private void applyRecordingUi(boolean recording) {
        this.isRecordingActive = recording;
        SwingUtilities.invokeLater(() -> {
            if (recording) {
                recStartMs = System.currentTimeMillis();
                lblRecBadge.setVisible(true);
                lblRecBadge.setText("● REC 00:00");
                if (btnRecord != null) {
                    btnRecord.setText("⏹ Dừng ghi");
                    btnRecord.setBackground(new Color(239, 68, 68));
                }
                if (recDurationTimer != null) recDurationTimer.stop();
                recDurationTimer = new javax.swing.Timer(1000, e -> {
                    long sec = (System.currentTimeMillis() - recStartMs) / 1000;
                    lblRecBadge.setText(String.format("● REC %02d:%02d", sec / 60, sec % 60));
                });
                recDurationTimer.start();
            } else {
                if (recDurationTimer != null) {
                    recDurationTimer.stop();
                    recDurationTimer = null;
                }
                lblRecBadge.setVisible(false);
                if (btnRecord != null) {
                    btnRecord.setText("⏺ Ghi âm");
                    btnRecord.setBackground(new Color(153, 27, 27));
                }
            }
        });
    }

    private void startPingTimer() {
        pingTimer = new javax.swing.Timer(2000, e -> tcpClient.sendPing());
        pingTimer.start();
    }

    private void toggleMic() {
        boolean currentMuted = captureService.isMuted();
        boolean newMuted = !currentMuted;
        captureService.setMuted(newMuted);
        visualizerBar.setMuted(newMuted);

        btnMicToggle.setText(newMuted ? LanguageManager.get("room.mic_off") : LanguageManager.get("room.mic_on"));
        btnMicToggle.setBackground(newMuted ? new Color(239, 68, 68) : new Color(34, 197, 94));

        tcpClient.sendStateChange(newMuted, !isCamActive);

        Participant self = participantMap.get(selfUserId);
        if (self != null) {
            self.setMicMuted(newMuted);
            ParticipantCard card = cardMap.get(selfUserId);
            if (card != null) card.updateState(self);
        }
    }

    private void toggleCam() {
        if (!isCamActive) {
            btnCamToggle.setEnabled(false);
            btnCamToggle.setText("⏳ Đang mở Cam...");
            new Thread(() -> {
                boolean started = webcamService.start(new WebcamCaptureService.FrameListener() {
                    @Override
                    public void onFrameCaptured(BufferedImage image, String base64Jpeg) {
                        SwingUtilities.invokeLater(() -> {
                            ParticipantCard selfCard = cardMap.get(selfUserId);
                            if (selfCard != null && isCamActive) {
                                selfCard.setVideoFrame(image);
                            }
                        });
                        tcpClient.sendVideoFrame(base64Jpeg);
                    }

                    @Override
                    public void onError(String message) {
                        SwingUtilities.invokeLater(() -> {
                            stopWebcam();
                            JOptionPane.showMessageDialog(RoomFrame.this, message, "Webcam", JOptionPane.WARNING_MESSAGE);
                        });
                    }
                });

                SwingUtilities.invokeLater(() -> {
                    btnCamToggle.setEnabled(true);
                    if (started) {
                        isCamActive = true;
                        btnCamToggle.setText(LanguageManager.get("room.cam_on"));
                        btnCamToggle.setBackground(new Color(14, 165, 233));
                        tcpClient.sendStateChange(captureService.isMuted(), false);

                        Participant self = participantMap.get(selfUserId);
                        if (self != null) {
                            self.setCamMuted(false);
                            ParticipantCard card = cardMap.get(selfUserId);
                            if (card != null) card.updateState(self);
                        }
                    } else {
                        isCamActive = false;
                        btnCamToggle.setText(LanguageManager.get("room.cam_off"));
                        btnCamToggle.setBackground(new Color(71, 85, 105));
                    }
                });
            }, "Webcam-Starter-Thread").start();
        } else {
            stopWebcam();
        }
    }

    private void stopWebcam() {
        webcamService.stop();
        isCamActive = false;
        SwingUtilities.invokeLater(() -> {
            btnCamToggle.setText(LanguageManager.get("room.cam_off"));
            btnCamToggle.setBackground(new Color(71, 85, 105));
            Participant self = participantMap.get(selfUserId);
            if (self != null) {
                self.setCamMuted(true);
                ParticipantCard card = cardMap.get(selfUserId);
                if (card != null) {
                    card.clearVideoFrame();
                    card.updateState(self);
                }
            }
        });
        tcpClient.sendStateChange(captureService.isMuted(), true);
    }

    private void toggleScreenShare() {
        if (!isScreenSharing.get()) {
            isScreenSharing.set(true);
            btnScreenShare.setText(LanguageManager.get("room.screen_stop"));
            btnScreenShare.setBackground(new Color(239, 68, 68));

            if (screenShareDialog == null) {
                screenShareDialog = new ScreenShareDialog(this);
            }
            screenShareDialog.setPresenterInfo("Bạn (Đang phát cho toàn bộ phòng họp)");
            screenShareDialog.setVisible(true);

            screenShareThread = new Thread(this::screenShareLoop, "Screen-Share-Thread");
            screenShareThread.setDaemon(true);
            screenShareThread.start();
        } else {
            stopScreenSharing();
        }
    }

    private void stopScreenSharing() {
        isScreenSharing.set(false);
        btnScreenShare.setText(LanguageManager.get("room.screen_share"));
        btnScreenShare.setBackground(new Color(51, 65, 85));
        if (screenShareDialog != null) {
            screenShareDialog.setVisible(false);
        }
        if (screenShareThread != null) {
            screenShareThread.interrupt();
            screenShareThread = null;
        }
    }

    private void screenShareLoop() {
        try {
            Robot robot = new Robot();
            Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
            Rectangle screenRect = new Rectangle(screenSize);

            while (isScreenSharing.get()) {
                long startTime = System.currentTimeMillis();

                BufferedImage screenshot = robot.createScreenCapture(screenRect);
                Image scaled = screenshot.getScaledInstance(960, 540, Image.SCALE_SMOOTH);
                BufferedImage resized = new BufferedImage(960, 540, BufferedImage.TYPE_INT_RGB);
                Graphics2D g2 = resized.createGraphics();
                g2.drawImage(scaled, 0, 0, null);
                g2.dispose();

                if (screenShareDialog != null && screenShareDialog.isVisible()) {
                    screenShareDialog.setImageDirect(resized);
                }

                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ImageIO.write(resized, "jpg", baos);
                String base64 = Base64.getEncoder().encodeToString(baos.toByteArray());
                tcpClient.sendScreenFrame(base64);

                long elapsed = System.currentTimeMillis() - startTime;
                Thread.sleep(Math.max(50, 180 - elapsed));
            }
        } catch (InterruptedException ignored) {
        } catch (Exception e) {
            SwingUtilities.invokeLater(this::stopScreenSharing);
        }
    }

    private void chooseAndUploadFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Chọn tệp tin chia sẻ (Chunking 64KB + SHA-256)");
        int res = chooser.showOpenDialog(this);
        if (res != JFileChooser.APPROVE_OPTION) return;

        File file = chooser.getSelectedFile();
        if (file == null || !file.exists()) return;

        if (file.length() > 50L * 1024 * 1024) {
            JOptionPane.showMessageDialog(this, "Kích thước tệp vượt quá giới hạn 50MB!", "Cảnh báo", JOptionPane.WARNING_MESSAGE);
            return;
        }

        FileTransferDialog.startChunkedUpload(this, serverHost, httpPort, roomId, displayName, file);
    }

    private void sendChat() {
        String text = txtChatInput.getText().trim();
        if (text.isEmpty()) return;

        txtChatInput.setText("");
        tcpClient.sendChatMessage(text);
    }

    public void updateAudioLevel(int level) {
        SwingUtilities.invokeLater(() -> visualizerBar.setLevel(level));
    }

    private void addParticipant(Participant p) {
        if (participantMap.containsKey(p.getUserId())) {
            cardMap.get(p.getUserId()).updateState(p);
            return;
        }

        participantMap.put(p.getUserId(), p);
        boolean isSelf = p.getUserId().equals(selfUserId);

        ParticipantCard card = new ParticipantCard(p, isSelf, isHost, targetId -> tcpClient.sendHostKick(targetId));
        cardMap.put(p.getUserId(), card);
        gridParticipants.add(card);
        gridParticipants.revalidate();
        gridParticipants.repaint();

        lblMemberCount.setText(LanguageManager.get("room.member_count") + participantMap.size());
    }

    private void removeParticipant(String userId) {
        participantMap.remove(userId);
        ParticipantCard card = cardMap.remove(userId);
        if (card != null) {
            gridParticipants.remove(card);
            gridParticipants.revalidate();
            gridParticipants.repaint();
        }
        lblMemberCount.setText(LanguageManager.get("room.member_count") + participantMap.size());
    }

    private void appendChat(String sender, String time, String content, boolean isSystem) {
        SwingUtilities.invokeLater(() -> {
            try {
                StyledDocument doc = txtChatHistory.getStyledDocument();
                SimpleAttributeSet attr = new SimpleAttributeSet();
                if (isSystem) {
                    StyleConstants.setForeground(attr, new Color(148, 163, 184));
                    StyleConstants.setItalic(attr, true);
                } else {
                    StyleConstants.setForeground(attr, new Color(226, 232, 240));
                }
                StyleConstants.setFontFamily(attr, "Segoe UI");
                StyleConstants.setFontSize(attr, 13);

                String line = "[" + time + "] " + sender + ": " + content + "\n";
                doc.insertString(doc.getLength(), line, attr);
                txtChatHistory.setCaretPosition(doc.getLength());
            } catch (Exception ignored) {}
        });
    }

    private void appendTranslatedLine(String badge, String translatedText) {
        SwingUtilities.invokeLater(() -> {
            try {
                StyledDocument doc = txtChatHistory.getStyledDocument();
                SimpleAttributeSet attr = new SimpleAttributeSet();
                StyleConstants.setForeground(attr, new Color(56, 189, 248));
                StyleConstants.setItalic(attr, true);
                StyleConstants.setFontFamily(attr, "Segoe UI");
                StyleConstants.setFontSize(attr, 12);

                String line = "   ↳ " + badge + ": " + translatedText + "\n";
                doc.insertString(doc.getLength(), line, attr);
                txtChatHistory.setCaretPosition(doc.getLength());
            } catch (Exception ignored) {}
        });
    }

    public void updateUiTexts() {
        SwingUtilities.invokeLater(() -> {
            setTitle(LanguageManager.get("room.title", "Phòng họp") + ": " + roomName + " (" + roomId + ") - VKU Conference");
            lblRoomIdTag.setText(LanguageManager.get("room.id_tag") + " " + roomId);
            btnCopy.setText(LanguageManager.get("room.btn_copy"));
            lblMemberCount.setText(LanguageManager.get("room.member_count") + participantMap.size());
            lblChatTitle.setText(LanguageManager.get("room.chat_title"));
            chkAutoTranslate.setText(LanguageManager.get("room.auto_translate"));
            lblTargetLang.setText(LanguageManager.get("room.target_lang_label"));
            btnSend.setText(LanguageManager.get("room.btn_send"));
            btnMicToggle.setText(LanguageManager.get(captureService.isMuted() ? "room.mic_off" : "room.mic_on"));
            btnCamToggle.setText(LanguageManager.get(isCamActive ? "room.cam_on" : "room.cam_off"));
            btnScreenShare.setText(LanguageManager.get(isScreenSharing.get() ? "room.screen_stop" : "room.screen_share"));
            lblVol.setText(LanguageManager.get("room.volume"));
            if (btnMuteAll != null) btnMuteAll.setText(LanguageManager.get("room.mute_all"));
            btnLeave.setText(LanguageManager.get("room.btn_leave"));
            cbAppLang.setSelectedItem(LanguageManager.getCurrentLanguage());
        });
    }

    private void leaveRoom() {
        int confirm = JOptionPane.showConfirmDialog(this, LanguageManager.get("room.leave_confirm", "Bạn có muốn rời khỏi phòng họp?"), "Xác nhận", JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            cleanupAndClose();
            openLobby();
        }
    }

    private void cleanupAndClose() {
        if (langListener != null) LanguageManager.removeListener(langListener);
        if (pingTimer != null) pingTimer.stop();
        if (recDurationTimer != null) recDurationTimer.stop();
        stopScreenSharing();
        webcamService.stop();
        videoDecodePool.shutdownNow();
        if (screenShareDialog != null) { screenShareDialog.dispose(); screenShareDialog = null; }
        if (qosMonitorDialog != null) { qosMonitorDialog.stopMonitor(); qosMonitorDialog = null; }
        if (pollDialog != null) { pollDialog.dispose(); pollDialog = null; }
        if (waitingRoomDialog != null) { waitingRoomDialog.dispose(); waitingRoomDialog = null; }
        captureService.stop();
        playbackService.stop();
        udpClient.stop();
        tcpClient.disconnect("Rời phòng");
        dispose();
    }

    private void openLobby() {
        SwingUtilities.invokeLater(() -> new LobbyFrame().setVisible(true));
    }

    // --- SỰ KIỆN TỪ TCP SIGNALING CLIENT ---
    @Override public void onJoinSuccess(String userId, boolean isHost, String roomName, List<Participant> participants) {}
    @Override public void onJoinRejected(String reason) {}

    @Override
    public void onUserJoined(Participant participant) {
        SwingUtilities.invokeLater(() -> {
            addParticipant(participant);
            appendChat("Hệ thống", new SimpleDateFormat("HH:mm:ss").format(new Date()),
                    participant.getDisplayName() + " đã tham gia phòng họp.", true);
        });
    }

    @Override
    public void onUserLeft(Participant participant) {
        SwingUtilities.invokeLater(() -> {
            removeParticipant(participant.getUserId());
            appendChat("Hệ thống", new SimpleDateFormat("HH:mm:ss").format(new Date()),
                    participant.getDisplayName() + " đã rời phòng họp.", true);
        });
    }

    @Override
    public void onChatMessage(ChatMessage message) {
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss");
        String time = sdf.format(new Date(message.getTimestamp()));

        appendChat(message.getSenderName(), time, message.getContent(), message.isSystemMessage());

        if (chkAutoTranslate.isSelected() && !message.isSystemMessage()) {
            String target = LanguageManager.getTargetLanguageCode();
            TranslatorService.translateAsync(message.getContent(), target).thenAccept(res -> {
                if (res != null && res.isSuccess() && !res.isSameLanguage()) {
                    appendTranslatedLine(res.getTargetBadge(), res.getTranslatedText());
                }
            });
        }
    }

    @Override
    public void onFileShared(String fileName, long fileSize, String downloadUrl, String uploader) {
        onFileSharedEx("", fileName, fileSize, downloadUrl, uploader, "");
    }

    @Override
    public void onFileSharedEx(String fileId, String fileName, long fileSize, String downloadUrl, String uploader, String sha256) {
        SwingUtilities.invokeLater(() -> {
            String time = new SimpleDateFormat("HH:mm:ss").format(new Date());
            String sizeStr = String.format("%.1f KB", fileSize / 1024.0);
            String shaShort = (sha256 != null && sha256.length() >= 12) ? (" | SHA-256: " + sha256.substring(0, 12) + "...") : "";
            appendChat("Tài liệu", time, uploader + " đã chia sẻ tệp [" + fileName + " - " + sizeStr + "]" + shaShort, true);

            // Không hiện popup hỏi tải lại cho chính người vừa gửi
            if (displayName.equals(uploader)) return;

            String fullUrl = downloadUrl.startsWith("http")
                    ? downloadUrl
                    : ("http://" + serverHost + ":" + httpPort + downloadUrl);

            int openChoice = JOptionPane.showConfirmDialog(
                    this,
                    uploader + " vừa chia sẻ tệp tin [" + fileName + "] (" + sizeStr + ").\n" +
                            (sha256 != null && !sha256.isEmpty() ? "SHA-256: " + sha256.substring(0, Math.min(24, sha256.length())) + "...\n" : "") +
                            "Bạn có muốn tải về bằng kênh phân mảnh (có Pause/Resume & kiểm tra SHA-256) không?",
                    "Tài liệu mới",
                    JOptionPane.YES_NO_OPTION
            );
            if (openChoice == JOptionPane.YES_OPTION) {
                JFileChooser saver = new JFileChooser();
                saver.setSelectedFile(new File(fileName));
                if (saver.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                    FileTransferDialog.startChunkedDownload(this, fullUrl, saver.getSelectedFile(), fileSize, sha256);
                }
            }
        });
    }

    @Override
    public void onWaitingRoomUpdate(boolean enabled, List<TcpSignalingClient.WaitingUser> waitingUsers) {
        this.waitingRoomEnabled = enabled;
        SwingUtilities.invokeLater(() -> {
            int count = waitingUsers != null ? waitingUsers.size() : 0;
            if (btnWaitingRoom != null) {
                btnWaitingRoom.setText("⏳ Phòng chờ (" + count + ")");
                btnWaitingRoom.setBackground(count > 0
                        ? new Color(239, 68, 68)
                        : (enabled ? new Color(217, 119, 6) : new Color(51, 65, 85)));
            }
            if (waitingRoomDialog == null && isHost) {
                waitingRoomDialog = new WaitingRoomDialog(this, tcpClient, enabled);
            }
            if (waitingRoomDialog != null) {
                waitingRoomDialog.updateWaitingList(enabled, waitingUsers);
                if (count > 0 && !waitingRoomDialog.isVisible()) {
                    waitingRoomDialog.setVisible(true);
                }
            }
        });
    }

    @Override
    public void onPollUpdated(PollData poll) {
        SwingUtilities.invokeLater(() -> {
            boolean isNewPoll = (pollDialog == null || pollDialog.getCurrentPoll() == null
                    || !poll.getPollId().equals(pollDialog.getCurrentPoll().getPollId()));
            if (pollDialog == null) {
                pollDialog = new PollDialog(this, tcpClient, selfUserId, isHost);
            }
            pollDialog.updatePoll(poll);
            if (isNewPoll && !poll.isClosed()) {
                appendChat("Bình chọn", new SimpleDateFormat("HH:mm:ss").format(new Date()),
                        poll.getCreatorName() + " đã mở bình chọn: \"" + poll.getQuestion() + "\"", true);
                pollDialog.setVisible(true);
            }
        });
    }

    @Override
    public void onRecordingStateChanged(boolean isRecording, String message, String fileName) {
        applyRecordingUi(isRecording);
        if (message != null && !message.isBlank()) {
            appendChat("Ghi âm", new SimpleDateFormat("HH:mm:ss").format(new Date()), message, true);
        }
    }

    @Override
    public void onScreenFrameReceived(String base64Jpeg) {
        SwingUtilities.invokeLater(() -> {
            if (screenShareDialog == null) {
                screenShareDialog = new ScreenShareDialog(this);
            }
            screenShareDialog.updateFrame(base64Jpeg);
        });
    }

    @Override
    public void onVideoFrameReceived(String senderUserId, String base64Jpeg) {
        if (senderUserId == null || base64Jpeg == null || base64Jpeg.isBlank()) return;
        if (videoDecodePool.isShutdown()) return;
        videoDecodePool.submit(() -> {
            try {
                byte[] bytes = Base64.getDecoder().decode(base64Jpeg);
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
                if (img != null) {
                    SwingUtilities.invokeLater(() -> {
                        ParticipantCard card = cardMap.get(senderUserId);
                        if (card != null) {
                            card.setVideoFrame(img);
                        }
                    });
                }
            } catch (Exception ignored) {}
        });
    }

    @Override
    public void onPingUpdated(long rttMs) {
        if (qosMonitorDialog != null) {
            qosMonitorDialog.recordPing(rttMs);
        }
        SwingUtilities.invokeLater(() -> {
            if (rttMs < 50) {
                lblPing.setText("🟢 " + rttMs + "ms");
                lblPing.setForeground(new Color(34, 197, 94));
            } else if (rttMs < 150) {
                lblPing.setText("🟡 " + rttMs + "ms");
                lblPing.setForeground(new Color(245, 158, 11));
            } else {
                lblPing.setText("🔴 " + rttMs + "ms");
                lblPing.setForeground(new Color(239, 68, 68));
            }
        });
    }

    @Override
    public void onStateChange(Participant participant) {
        SwingUtilities.invokeLater(() -> {
            ParticipantCard card = cardMap.get(participant.getUserId());
            if (card != null) {
                card.updateState(participant);
            }
        });
    }

    @Override
    public void onKicked(String reason) {
        SwingUtilities.invokeLater(() -> {
            JOptionPane.showMessageDialog(this, reason != null ? reason : "Bạn đã bị mời ra khỏi phòng họp.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            cleanupAndClose();
            openLobby();
        });
    }

    @Override
    public void onDisconnected(String reason) {
        SwingUtilities.invokeLater(() -> {
            JOptionPane.showMessageDialog(this, reason, "Mất kết nối", JOptionPane.ERROR_MESSAGE);
            cleanupAndClose();
            openLobby();
        });
    }
}
