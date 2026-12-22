package vn.vku.dacs4.client.ui;

import com.google.gson.JsonObject;
import vn.vku.dacs4.common.Constants;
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

/**
 * Màn hình Đăng nhập / Đăng ký tài khoản Client xác thực qua REST API + CSDL SQLite trên Server.
 */
public class AuthFrame extends JFrame {
    private JComboBox<LanguageManager.Language> cbLanguage;
    private JLabel lblTitle;
    private JLabel lblSub;
    private JPanel serverCard;
    private JLabel lblServerIp;
    private JTextField txtServerIp;
    private JButton btnScanLan;
    private JLabel lblServerPort;
    private JTextField txtServerPort;

    private JTabbedPane tabbedPane;

    // Tab Đăng nhập
    private JLabel lblLoginUser;
    private JTextField txtLoginUser;
    private JLabel lblLoginPass;
    private JPasswordField txtLoginPass;
    private JButton btnLogin;

    // Tab Đăng ký
    private JLabel lblRegUser;
    private JTextField txtRegUser;
    private JLabel lblRegDisplay;
    private JTextField txtRegDisplay;
    private JLabel lblRegEmail;
    private JTextField txtRegEmail;
    private JLabel lblRegPass;
    private JPasswordField txtRegPass;
    private JLabel lblRegConfirm;
    private JPasswordField txtRegConfirm;
    private JButton btnRegister;
    private JButton btnGuest;

    private JLabel lblHint;
    private LanguageManager.LanguageChangeListener langListener;

    public AuthFrame() {
        this("127.0.0.1", "8080");
    }

    public AuthFrame(String initialIp, String initialPort) {
        initUI(initialIp, initialPort);
    }

    private void initUI(String initialIp, String initialPort) {
        setTitle(LanguageManager.get("auth.window_title") + " - " + Constants.APP_NAME);
        setSize(490, 615);
        setResizable(false);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel mainPanel = new JPanel();
        mainPanel.setLayout(new BoxLayout(mainPanel, BoxLayout.Y_AXIS));
        mainPanel.setBackground(new Color(15, 23, 42));
        mainPanel.setBorder(new EmptyBorder(14, 24, 18, 24));

        // 0. Ngôn ngữ
        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        topRow.setOpaque(false);
        JLabel lblLang = new JLabel("🌐 Language:");
        lblLang.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblLang.setForeground(new Color(148, 163, 184));
        cbLanguage = new JComboBox<>(LanguageManager.Language.values());
        cbLanguage.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cbLanguage.setSelectedItem(LanguageManager.getCurrentLanguage());
        cbLanguage.addActionListener(e -> {
            LanguageManager.Language sel = (LanguageManager.Language) cbLanguage.getSelectedItem();
            if (sel != null) LanguageManager.setCurrentLanguage(sel);
        });
        topRow.add(lblLang);
        topRow.add(cbLanguage);
        mainPanel.add(topRow);
        mainPanel.add(Box.createVerticalStrut(4));

        // 1. Header
        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setOpaque(false);

        lblTitle = new JLabel(LanguageManager.get("auth.title"));
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 17));
        lblTitle.setForeground(Color.WHITE);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        lblSub = new JLabel(LanguageManager.get("auth.subtitle"));
        lblSub.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblSub.setForeground(new Color(148, 163, 184));
        lblSub.setAlignmentX(Component.CENTER_ALIGNMENT);

        header.add(lblTitle);
        header.add(Box.createVerticalStrut(4));
        header.add(lblSub);
        mainPanel.add(header);
        mainPanel.add(Box.createVerticalStrut(14));

        // 2. Kết nối máy chủ
        serverCard = createSectionCard(LanguageManager.get("auth.server_card"));
        serverCard.setLayout(new GridLayout(2, 2, 8, 8));

        lblServerIp = createLabel(LanguageManager.get("lobby.server_ip"));
        serverCard.add(lblServerIp);

        JPanel ipRow = new JPanel(new BorderLayout(4, 0));
        ipRow.setOpaque(false);
        txtServerIp = createTextField(initialIp != null && !initialIp.isBlank() ? initialIp : "127.0.0.1");
        btnScanLan = new JButton("📡 LAN");
        btnScanLan.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnScanLan.setBackground(new Color(14, 165, 233));
        btnScanLan.setForeground(Color.WHITE);
        btnScanLan.addActionListener(e -> openLanScanner());
        ipRow.add(txtServerIp, BorderLayout.CENTER);
        ipRow.add(btnScanLan, BorderLayout.EAST);
        serverCard.add(ipRow);

        lblServerPort = createLabel(LanguageManager.get("lobby.server_port"));
        serverCard.add(lblServerPort);
        txtServerPort = createTextField(initialPort != null && !initialPort.isBlank() ? initialPort : "8080");
        serverCard.add(txtServerPort);

        mainPanel.add(serverCard);
        mainPanel.add(Box.createVerticalStrut(14));

        // 3. Tabs Đăng nhập / Đăng ký
        tabbedPane = new JTabbedPane();
        tabbedPane.setFont(new Font("Segoe UI", Font.BOLD, 12));

        // TAB 1: Đăng nhập
        JPanel tabLogin = new JPanel(new GridLayout(3, 2, 10, 14));
        tabLogin.setBackground(new Color(30, 41, 59));
        tabLogin.setBorder(new EmptyBorder(24, 18, 24, 18));

        lblLoginUser = createLabel(LanguageManager.get("auth.username"));
        tabLogin.add(lblLoginUser);
        txtLoginUser = createTextField("");
        tabLogin.add(txtLoginUser);

        lblLoginPass = createLabel(LanguageManager.get("auth.password"));
        tabLogin.add(lblLoginPass);
        txtLoginPass = new JPasswordField();
        styleInputField(txtLoginPass);
        txtLoginPass.addActionListener(e -> executeLogin());
        tabLogin.add(txtLoginPass);

        btnLogin = new JButton(LanguageManager.get("auth.btn_login"));
        btnLogin.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnLogin.setBackground(new Color(79, 70, 229));
        btnLogin.setForeground(Color.WHITE);
        btnLogin.addActionListener(e -> executeLogin());

        tabLogin.add(new JLabel(""));
        tabLogin.add(btnLogin);
        tabbedPane.addTab(LanguageManager.get("auth.tab_login"), tabLogin);

        // TAB 2: Đăng ký
        JPanel tabReg = new JPanel(new GridLayout(6, 2, 8, 8));
        tabReg.setBackground(new Color(30, 41, 59));
        tabReg.setBorder(new EmptyBorder(14, 18, 14, 18));

        lblRegUser = createLabel(LanguageManager.get("auth.username"));
        tabReg.add(lblRegUser);
        txtRegUser = createTextField("");
        tabReg.add(txtRegUser);

        lblRegDisplay = createLabel(LanguageManager.get("auth.display_name"));
        tabReg.add(lblRegDisplay);
        txtRegDisplay = createTextField("");
        tabReg.add(txtRegDisplay);

        lblRegEmail = createLabel(LanguageManager.get("auth.email"));
        tabReg.add(lblRegEmail);
        txtRegEmail = createTextField("");
        tabReg.add(txtRegEmail);

        lblRegPass = createLabel(LanguageManager.get("auth.password"));
        tabReg.add(lblRegPass);
        txtRegPass = new JPasswordField();
        styleInputField(txtRegPass);
        tabReg.add(txtRegPass);

        lblRegConfirm = createLabel(LanguageManager.get("auth.confirm_password"));
        tabReg.add(lblRegConfirm);
        txtRegConfirm = new JPasswordField();
        styleInputField(txtRegConfirm);
        txtRegConfirm.addActionListener(e -> executeRegister());
        tabReg.add(txtRegConfirm);

        btnRegister = new JButton(LanguageManager.get("auth.btn_register"));
        btnRegister.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnRegister.setBackground(new Color(34, 197, 94));
        btnRegister.setForeground(Color.WHITE);
        btnRegister.addActionListener(e -> executeRegister());

        tabReg.add(new JLabel(""));
        tabReg.add(btnRegister);
        tabbedPane.addTab(LanguageManager.get("auth.tab_register"), tabReg);

        mainPanel.add(tabbedPane);
        mainPanel.add(Box.createVerticalStrut(10));

        // 3B. Nút vào nhanh bằng tư cách Khách (Không cần tài khoản)
        btnGuest = new JButton(LanguageManager.get("auth.btn_guest"));
        btnGuest.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnGuest.setBackground(new Color(51, 65, 85));
        btnGuest.setForeground(new Color(226, 232, 240));
        btnGuest.setAlignmentX(Component.CENTER_ALIGNMENT);
        btnGuest.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        btnGuest.addActionListener(e -> continueAsGuest());
        mainPanel.add(btnGuest);
        mainPanel.add(Box.createVerticalStrut(8));

        // 4. Gợi ý nhỏ
        lblHint = new JLabel(LanguageManager.get("auth.hint"));
        lblHint.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblHint.setForeground(new Color(148, 163, 184));
        lblHint.setAlignmentX(Component.CENTER_ALIGNMENT);
        mainPanel.add(lblHint);

        setContentPane(mainPanel);

        langListener = newLang -> updateUiTexts();
        LanguageManager.addListener(langListener);
    }

    private void updateUiTexts() {
        setTitle(LanguageManager.get("auth.window_title") + " - " + Constants.APP_NAME);
        lblTitle.setText(LanguageManager.get("auth.title"));
        lblSub.setText(LanguageManager.get("auth.subtitle"));
        serverCard.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(51, 65, 85)),
                LanguageManager.get("auth.server_card"), 0, 0, new Font("Segoe UI", Font.BOLD, 12), new Color(148, 163, 184)
        ));
        lblServerIp.setText(LanguageManager.get("lobby.server_ip"));
        lblServerPort.setText(LanguageManager.get("lobby.server_port"));

        tabbedPane.setTitleAt(0, LanguageManager.get("auth.tab_login"));
        tabbedPane.setTitleAt(1, LanguageManager.get("auth.tab_register"));

        lblLoginUser.setText(LanguageManager.get("auth.username"));
        lblLoginPass.setText(LanguageManager.get("auth.password"));
        btnLogin.setText(LanguageManager.get("auth.btn_login"));

        lblRegUser.setText(LanguageManager.get("auth.username"));
        lblRegDisplay.setText(LanguageManager.get("auth.display_name"));
        lblRegEmail.setText(LanguageManager.get("auth.email"));
        lblRegPass.setText(LanguageManager.get("auth.password"));
        lblRegConfirm.setText(LanguageManager.get("auth.confirm_password"));
        btnRegister.setText(LanguageManager.get("auth.btn_register"));
        if (btnGuest != null) btnGuest.setText(LanguageManager.get("auth.btn_guest"));
        lblHint.setText(LanguageManager.get("auth.hint"));

        if (cbLanguage.getSelectedItem() != LanguageManager.getCurrentLanguage()) {
            cbLanguage.setSelectedItem(LanguageManager.getCurrentLanguage());
        }
    }

    private void openLanScanner() {
        LanDiscoveryDialog dialog = new LanDiscoveryDialog(this, (ip, httpPort, roomId) -> {
            txtServerIp.setText(ip);
            txtServerPort.setText(String.valueOf(httpPort));
        });
        dialog.setVisible(true);
    }

    private void executeLogin() {
        String serverIp = txtServerIp.getText().trim();
        String portStr = txtServerPort.getText().trim();
        String username = txtLoginUser.getText().trim();
        String password = new String(txtLoginPass.getPassword());

        if (serverIp.isEmpty() || username.isEmpty() || password.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập Máy chủ IP, Tên đăng nhập và Mật khẩu!", "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
            return;
        }

        int httpPort;
        try {
            httpPort = Integer.parseInt(portStr);
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Cổng HTTP không hợp lệ!", "Lỗi", JOptionPane.ERROR_MESSAGE);
            return;
        }

        setButtonsEnabled(false);
        new Thread(() -> {
            try {
                JsonObject req = new JsonObject();
                req.addProperty("username", username);
                req.addProperty("password", password);

                JsonObject res = postJson("http://" + serverIp + ":" + httpPort + "/api/auth/login", req);
                if (res != null && res.has("success") && res.get("success").getAsBoolean()) {
                    UserAccount user = JsonUtils.fromJson(res.get("user").toString(), UserAccount.class);
                    SwingUtilities.invokeLater(() -> proceedToLobby(serverIp, httpPort, user));
                } else {
                    String err = (res != null && res.has("message")) ? res.get("message").getAsString()
                            : (res != null && res.has("error") ? res.get("error").getAsString() : "Đăng nhập thất bại!");
                    SwingUtilities.invokeLater(() -> {
                        setButtonsEnabled(true);
                        JOptionPane.showMessageDialog(this, err, "Đăng nhập thất bại", JOptionPane.WARNING_MESSAGE);
                    });
                }
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    setButtonsEnabled(true);
                    JOptionPane.showMessageDialog(this,
                            "Không thể kết nối tới Máy chủ xác thực (" + serverIp + ":" + httpPort + "):\n" + ex.getMessage(),
                            "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                });
            }
        }).start();
    }

    private void executeRegister() {
        String serverIp = txtServerIp.getText().trim();
        String portStr = txtServerPort.getText().trim();
        String username = txtRegUser.getText().trim();
        String displayName = txtRegDisplay.getText().trim();
        String email = txtRegEmail.getText().trim();
        String password = new String(txtRegPass.getPassword());
        String confirm = new String(txtRegConfirm.getPassword());

        if (serverIp.isEmpty() || username.isEmpty() || password.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập đầy đủ Tên đăng nhập và Mật khẩu!", "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!password.equals(confirm)) {
            JOptionPane.showMessageDialog(this, "Mật khẩu nhập lại không khớp!", "Lỗi mật khẩu", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (displayName.isEmpty()) {
            displayName = username;
        }

        int httpPort;
        try {
            httpPort = Integer.parseInt(portStr);
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Cổng HTTP không hợp lệ!", "Lỗi", JOptionPane.ERROR_MESSAGE);
            return;
        }

        final String finalDisplay = displayName;
        setButtonsEnabled(false);
        new Thread(() -> {
            try {
                JsonObject req = new JsonObject();
                req.addProperty("username", username);
                req.addProperty("password", password);
                req.addProperty("displayName", finalDisplay);
                req.addProperty("email", email);

                JsonObject res = postJson("http://" + serverIp + ":" + httpPort + "/api/auth/register", req);
                if (res != null && res.has("success") && res.get("success").getAsBoolean()) {
                    UserAccount user = JsonUtils.fromJson(res.get("user").toString(), UserAccount.class);
                    SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(this,
                                "Đăng ký tài khoản '" + user.getUsername() + "' thành công! Đã lưu vào SQLite trên Server.",
                                "Đăng ký thành công", JOptionPane.INFORMATION_MESSAGE);
                        proceedToLobby(serverIp, httpPort, user);
                    });
                } else {
                    String err = (res != null && res.has("message")) ? res.get("message").getAsString()
                            : (res != null && res.has("error") ? res.get("error").getAsString() : "Đăng ký thất bại!");
                    SwingUtilities.invokeLater(() -> {
                        setButtonsEnabled(true);
                        JOptionPane.showMessageDialog(this, err, "Đăng ký thất bại", JOptionPane.WARNING_MESSAGE);
                    });
                }
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    setButtonsEnabled(true);
                    JOptionPane.showMessageDialog(this,
                            "Không thể kết nối tới Máy chủ (" + serverIp + ":" + httpPort + "):\n" + ex.getMessage(),
                            "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                });
            }
        }).start();
    }

    private void continueAsGuest() {
        String serverIp = txtServerIp.getText().trim();
        if (serverIp.isEmpty()) serverIp = "127.0.0.1";
        int httpPort = 8080;
        try {
            httpPort = Integer.parseInt(txtServerPort.getText().trim());
        } catch (NumberFormatException ignored) {}
        proceedToLobby(serverIp, httpPort, null);
    }

    private void proceedToLobby(String serverIp, int httpPort, UserAccount user) {
        if (langListener != null) {
            LanguageManager.removeListener(langListener);
        }
        LobbyFrame lobby = new LobbyFrame(serverIp, httpPort, user);
        dispose();
        lobby.setVisible(true);
    }

    private void setButtonsEnabled(boolean enabled) {
        btnLogin.setEnabled(enabled);
        btnRegister.setEnabled(enabled);
        if (btnGuest != null) btnGuest.setEnabled(enabled);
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
