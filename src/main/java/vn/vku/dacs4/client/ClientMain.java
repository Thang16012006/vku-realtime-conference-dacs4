package vn.vku.dacs4.client;

import com.formdev.flatlaf.FlatDarkLaf;
import vn.vku.dacs4.client.ui.AuthFrame;

import javax.swing.*;
import java.util.logging.Logger;

/**
 * Điểm khởi chạy ứng dụng Máy khách Hội thảo Trực tuyến VKU (Client Main Entry Point).
 * Khởi tạo giao diện Swing hiện đại FlatDarkLaf và mở màn hình Đăng nhập/Đăng ký SQLite (AuthFrame).
 */
public class ClientMain {
    private static final Logger LOGGER = Logger.getLogger(ClientMain.class.getName());

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                FlatDarkLaf.setup();
                // Tùy chỉnh bo góc mềm mại cho các nút và trường nhập liệu
                UIManager.put("Button.arc", 8);
                UIManager.put("Component.arc", 8);
                UIManager.put("ProgressBar.arc", 8);
                UIManager.put("TextComponent.arc", 8);
            } catch (Exception e) {
                LOGGER.warning("Không thể khởi tạo FlatDarkLaf, sử dụng LookAndFeel mặc định: " + e.getMessage());
            }

            AuthFrame auth = new AuthFrame();
            auth.setVisible(true);
        });
    }
}
