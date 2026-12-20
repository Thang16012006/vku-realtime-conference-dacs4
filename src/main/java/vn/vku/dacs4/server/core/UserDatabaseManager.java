package vn.vku.dacs4.server.core;

import vn.vku.dacs4.common.HashUtils;
import vn.vku.dacs4.common.model.UserAccount;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Quản lý cơ sở dữ liệu SQLite (data/vku_conference.db) lưu trữ danh sách tài khoản
 * đăng ký/đăng nhập cho Hệ thống Hội thảo Trực tuyến VKU.
 */
public class UserDatabaseManager {
    private static final Logger LOGGER = Logger.getLogger(UserDatabaseManager.class.getName());
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{3,32}$");

    public static class AuthResult {
        public final boolean success;
        public final String message;
        public final UserAccount user;

        public AuthResult(boolean success, String message, UserAccount user) {
            this.success = success;
            this.message = message;
            this.user = user;
        }
    }

    public interface UserChangeListener {
        void onUsersChanged();
    }

    private final Path dbPath;
    private final String jdbcUrl;
    private final Object dbLock = new Object();
    private final CopyOnWriteArrayList<UserChangeListener> listeners = new CopyOnWriteArrayList<>();

    public UserDatabaseManager() {
        this(Paths.get("data", "vku_conference.db"));
    }

    public UserDatabaseManager(Path dbPath) {
        this.dbPath = dbPath.toAbsolutePath().normalize();
        this.jdbcUrl = "jdbc:sqlite:" + this.dbPath.toString();
        initDatabase();
    }

    private void initDatabase() {
        synchronized (dbLock) {
            try {
                Class.forName("org.sqlite.JDBC");
                Files.createDirectories(dbPath.getParent());

                try (Connection conn = DriverManager.getConnection(jdbcUrl);
                     Statement stmt = conn.createStatement()) {
                    stmt.execute("PRAGMA journal_mode=WAL;");
                    stmt.execute("""
                        CREATE TABLE IF NOT EXISTS users (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            username TEXT NOT NULL UNIQUE COLLATE NOCASE,
                            password_hash TEXT NOT NULL,
                            display_name TEXT NOT NULL,
                            email TEXT DEFAULT '',
                            role TEXT DEFAULT 'USER',
                            created_at INTEGER NOT NULL,
                            last_login_at INTEGER DEFAULT 0,
                            login_count INTEGER DEFAULT 0
                        );
                    """);

                    // Tự tạo tài khoản quản trị mẫu nếu bảng trống để tiện kiểm thử/demo
                    try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM users")) {
                        if (rs.next() && rs.getInt(1) == 0) {
                            insertDefaultUser(conn, "admin", "123456", "Quản trị viên VKU", "admin@vku.udn.vn", "ADMIN");
                        }
                    }
                }
                LOGGER.info("Đã khởi tạo CSDL SQLite thành công tại: " + dbPath);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Lỗi khởi tạo cơ sở dữ liệu SQLite tại " + dbPath, e);
            }
        }
    }

    private void insertDefaultUser(Connection conn, String username, String password,
                                   String displayName, String email, String role) throws Exception {
        String sql = "INSERT INTO users (username, password_hash, display_name, email, role, created_at, last_login_at, login_count) VALUES (?, ?, ?, ?, ?, ?, 0, 0)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, hashPassword(username, password));
            ps.setString(3, displayName);
            ps.setString(4, email);
            ps.setString(5, role);
            ps.setLong(6, System.currentTimeMillis());
            ps.executeUpdate();
        }
    }

    public AuthResult register(String username, String password, String displayName, String email) {
        if (username == null || username.isBlank()) {
            return new AuthResult(false, "Tên đăng nhập không được để trống!", null);
        }
        String cleanUser = username.trim();
        if (!USERNAME_PATTERN.matcher(cleanUser).matches()) {
            return new AuthResult(false, "Tên đăng nhập phải dài 3-32 ký tự (chỉ gồm chữ, số, dấu chấm, gạch dưới, gạch ngang)!", null);
        }
        if (password == null || password.length() < 4) {
            return new AuthResult(false, "Mật khẩu phải có ít nhất 4 ký tự!", null);
        }
        String cleanDisplay = (displayName == null || displayName.isBlank()) ? cleanUser : displayName.trim();
        String cleanEmail = (email == null) ? "" : email.trim();

        synchronized (dbLock) {
            try (Connection conn = DriverManager.getConnection(jdbcUrl)) {
                // Kiểm tra trùng tên đăng nhập
                try (PreparedStatement check = conn.prepareStatement("SELECT id FROM users WHERE LOWER(username) = LOWER(?)")) {
                    check.setString(1, cleanUser);
                    try (ResultSet rs = check.executeQuery()) {
                        if (rs.next()) {
                            return new AuthResult(false, "Tên đăng nhập '" + cleanUser + "' đã tồn tại trong hệ thống!", null);
                        }
                    }
                }

                long now = System.currentTimeMillis();
                String hash = hashPassword(cleanUser, password);
                String insertSql = "INSERT INTO users (username, password_hash, display_name, email, role, created_at, last_login_at, login_count) VALUES (?, ?, ?, ?, 'USER', ?, ?, 1)";

                long newId = -1;
                try (PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, cleanUser);
                    ps.setString(2, hash);
                    ps.setString(3, cleanDisplay);
                    ps.setString(4, cleanEmail);
                    ps.setLong(5, now);
                    ps.setLong(6, now);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (keys.next()) {
                            newId = keys.getLong(1);
                        }
                    }
                }

                UserAccount account = new UserAccount(newId, cleanUser, cleanDisplay, cleanEmail, "USER", now, now, 1);
                notifyListeners();
                return new AuthResult(true, "Đăng ký tài khoản thành công!", account);
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Lỗi đăng ký tài khoản SQLite", e);
                return new AuthResult(false, "Lỗi cơ sở dữ liệu: " + e.getMessage(), null);
            }
        }
    }

    public AuthResult login(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            return new AuthResult(false, "Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu!", null);
        }
        String cleanUser = username.trim();

        synchronized (dbLock) {
            try (Connection conn = DriverManager.getConnection(jdbcUrl)) {
                String sql = "SELECT id, username, password_hash, display_name, email, role, created_at, last_login_at, login_count FROM users WHERE LOWER(username) = LOWER(?)";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, cleanUser);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            return new AuthResult(false, "Tài khoản không tồn tại!", null);
                        }
                        long id = rs.getLong("id");
                        String storedUser = rs.getString("username");
                        String storedHash = rs.getString("password_hash");
                        String displayName = rs.getString("display_name");
                        String email = rs.getString("email");
                        String role = rs.getString("role");
                        long createdAt = rs.getLong("created_at");
                        int loginCount = rs.getInt("login_count");

                        String inputHash = hashPassword(storedUser, password);
                        if (!storedHash.equalsIgnoreCase(inputHash)) {
                            return new AuthResult(false, "Mật khẩu không chính xác!", null);
                        }

                        long now = System.currentTimeMillis();
                        int nextCount = loginCount + 1;
                        try (PreparedStatement upd = conn.prepareStatement("UPDATE users SET last_login_at = ?, login_count = ? WHERE id = ?")) {
                            upd.setLong(1, now);
                            upd.setInt(2, nextCount);
                            upd.setLong(3, id);
                            upd.executeUpdate();
                        }

                        UserAccount account = new UserAccount(id, storedUser, displayName, email, role, createdAt, now, nextCount);
                        notifyListeners();
                        return new AuthResult(true, "Đăng nhập thành công!", account);
                    }
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Lỗi đăng nhập SQLite", e);
                return new AuthResult(false, "Lỗi cơ sở dữ liệu: " + e.getMessage(), null);
            }
        }
    }

    public List<UserAccount> getAllUsers() {
        List<UserAccount> list = new ArrayList<>();
        synchronized (dbLock) {
            try (Connection conn = DriverManager.getConnection(jdbcUrl);
                 PreparedStatement ps = conn.prepareStatement(
                         "SELECT id, username, display_name, email, role, created_at, last_login_at, login_count FROM users ORDER BY id DESC");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new UserAccount(
                            rs.getLong("id"),
                            rs.getString("username"),
                            rs.getString("display_name"),
                            rs.getString("email"),
                            rs.getString("role"),
                            rs.getLong("created_at"),
                            rs.getLong("last_login_at"),
                            rs.getInt("login_count")
                    ));
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Lỗi đọc danh sách tài khoản SQLite", e);
            }
        }
        return list;
    }

    public int getUserCount() {
        synchronized (dbLock) {
            try (Connection conn = DriverManager.getConnection(jdbcUrl);
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM users")) {
                if (rs.next()) return rs.getInt(1);
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Lỗi đếm số lượng tài khoản SQLite", e);
            }
        }
        return 0;
    }

    public boolean deleteUser(long userId) {
        synchronized (dbLock) {
            try (Connection conn = DriverManager.getConnection(jdbcUrl)) {
                // Không cho xóa tài khoản quản trị mặc định 'admin'
                try (PreparedStatement check = conn.prepareStatement("SELECT username FROM users WHERE id = ?")) {
                    check.setLong(1, userId);
                    try (ResultSet rs = check.executeQuery()) {
                        if (!rs.next()) return false;
                        if ("admin".equalsIgnoreCase(rs.getString("username"))) {
                            return false;
                        }
                    }
                }
                try (PreparedStatement del = conn.prepareStatement("DELETE FROM users WHERE id = ?")) {
                    del.setLong(1, userId);
                    int rows = del.executeUpdate();
                    if (rows > 0) {
                        notifyListeners();
                        return true;
                    }
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Lỗi xóa tài khoản SQLite", e);
            }
        }
        return false;
    }

    private String hashPassword(String username, String password) throws Exception {
        String salted = "VKU_DACS4::" + username.toLowerCase() + "::" + password;
        return HashUtils.sha256(salted.getBytes(StandardCharsets.UTF_8));
    }

    public Path getDbPath() {
        return dbPath;
    }

    public void addChangeListener(UserChangeListener listener) {
        if (listener != null) listeners.add(listener);
    }

    public void removeChangeListener(UserChangeListener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners() {
        for (UserChangeListener l : listeners) {
            try {
                l.onUsersChanged();
            } catch (Exception ignored) {}
        }
    }
}
