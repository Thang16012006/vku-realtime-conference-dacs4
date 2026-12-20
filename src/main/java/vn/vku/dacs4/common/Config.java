package vn.vku.dacs4.common;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Quản lý đọc cấu hình hệ thống từ config.properties hoặc classpath.
 * Hỗ trợ fallback về giá trị mặc định nếu tệp cấu hình không tồn tại.
 */
public class Config {
    private static final Logger LOGGER = Logger.getLogger(Config.class.getName());
    private static final Properties properties = new Properties();

    static {
        loadConfig();
    }

    private static void loadConfig() {
        // 1. Thử nạp từ file ngoài thư mục hiện tại
        File externalFile = new File("config.properties");
        if (externalFile.exists() && externalFile.isFile()) {
            try (InputStream is = new FileInputStream(externalFile)) {
                properties.load(is);
                LOGGER.info("Đã nạp cấu hình từ tệp ngoài: " + externalFile.getAbsolutePath());
                return;
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Không thể đọc config.properties ngoài, thử nạp từ classpath", e);
            }
        }

        // 2. Thử nạp từ Classpath resources
        try (InputStream is = Config.class.getClassLoader().getResourceAsStream("config.properties")) {
            if (is != null) {
                properties.load(is);
                LOGGER.info("Đã nạp cấu hình từ classpath resource: config.properties");
                return;
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Không tìm thấy config.properties trong classpath, dùng giá trị mặc định", e);
        }

        LOGGER.info("Sử dụng các giá trị cấu hình mặc định (Constants)");
    }

    public static String get(String key, String defaultValue) {
        return properties.getProperty(key, defaultValue);
    }

    public static int getInt(String key, int defaultValue) {
        String val = properties.getProperty(key);
        if (val != null) {
            try {
                return Integer.parseInt(val.trim());
            } catch (NumberFormatException e) {
                LOGGER.warning("Giá trị cấu hình không hợp lệ cho key " + key + ": " + val);
            }
        }
        return defaultValue;
    }

    public static float getFloat(String key, float defaultValue) {
        String val = properties.getProperty(key);
        if (val != null) {
            try {
                return Float.parseFloat(val.trim());
            } catch (NumberFormatException e) {
                LOGGER.warning("Giá trị float không hợp lệ cho key " + key + ": " + val);
            }
        }
        return defaultValue;
    }

    public static boolean getBoolean(String key, boolean defaultValue) {
        String val = properties.getProperty(key);
        if (val != null) {
            return Boolean.parseBoolean(val.trim());
        }
        return defaultValue;
    }

    public static String getServerHost() {
        return get("server.host", Constants.DEFAULT_HOST);
    }

    public static int getHttpPort() {
        return getInt("server.http.port", Constants.DEFAULT_HTTP_PORT);
    }

    public static int getTcpPort() {
        return getInt("server.tcp.port", Constants.DEFAULT_TCP_PORT);
    }

    public static int getUdpPort() {
        return getInt("server.udp.port", Constants.DEFAULT_UDP_PORT);
    }

    public static int getDiscoveryPort() {
        return getInt("server.discovery.port", Constants.DEFAULT_DISCOVERY_PORT);
    }

    public static String getWebRoot() {
        return get("server.web.root", Constants.DEFAULT_WEB_ROOT);
    }
}
