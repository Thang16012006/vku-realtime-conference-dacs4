package vn.vku.dacs4.server;

import com.formdev.flatlaf.FlatDarkLaf;
import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.server.core.ConferenceServer;
import vn.vku.dacs4.server.ui.ServerDashboardFrame;

import javax.swing.*;
import java.awt.*;
import java.util.logging.Logger;

/**
 * Điểm khởi chạy chính của máy chủ Hội thảo trực tuyến VKU (Server Main Entry Point).
 * Hỗ trợ tự động nhận diện chế độ GUI (Swing FlatLaf) hoặc chế độ dòng lệnh Console (--cli).
 */
public class ServerMain {
    private static final Logger LOGGER = Logger.getLogger(ServerMain.class.getName());

    public static void main(String[] args) {
        boolean runCli = false;
        for (String arg : args) {
            if ("--cli".equalsIgnoreCase(arg) || "--nogui".equalsIgnoreCase(arg) || "-c".equalsIgnoreCase(arg)) {
                runCli = true;
                break;
            }
        }

        if (GraphicsEnvironment.isHeadless()) {
            runCli = true;
        }

        ConferenceServer server = new ConferenceServer();

        // Đăng ký hook tắt an toàn khi người dùng bấm Ctrl+C hoặc tắt tiến trình
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n[SHUTDOWN] Đang đóng hệ thống máy chủ hội thảo VKU...");
            server.stop();
        }, "Server-Shutdown-Hook"));

        if (runCli) {
            startCliMode(server);
        } else {
            startGuiMode(server);
        }
    }

    private static void startCliMode(ConferenceServer server) {
        System.out.println("===============================================================");
        System.out.println("  " + Constants.APP_NAME + " - Phiên bản " + Constants.APP_VERSION);
        System.out.println("  Chế độ: Console / Headless Server (CLI)");
        System.out.println("===============================================================");
        try {
            server.start();
            System.out.println("Web Server HTTP: http://localhost:" + server.getHttpPort());
            System.out.println("TCP Signaling:   port " + server.getTcpPort());
            System.out.println("UDP Media:       port " + server.getUdpPort());
            System.out.println("Nhấn Enter hoặc Ctrl+C để dừng máy chủ...");
            
            // Giữ tiến trình sống
            System.in.read();
            server.stop();
        } catch (Exception e) {
            System.err.println("Lỗi khởi chạy máy chủ: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void startGuiMode(ConferenceServer server) {
        SwingUtilities.invokeLater(() -> {
            try {
                FlatDarkLaf.setup();
            } catch (Exception ignored) {}

            ServerDashboardFrame frame = new ServerDashboardFrame(server);
            frame.setVisible(true);

            // Tự động khởi động máy chủ ngay khi mở cửa sổ
            new Thread(() -> {
                try {
                    server.start();
                } catch (Exception e) {
                    LOGGER.warning("Không thể tự động bật server khi khởi động GUI: " + e.getMessage());
                }
            }).start();
        });
    }
}
