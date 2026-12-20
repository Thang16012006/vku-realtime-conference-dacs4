package vn.vku.dacs4.common.model;

/**
 * Mô hình tài khoản người dùng lưu trữ trong cơ sở dữ liệu SQLite (bảng users).
 * Không chứa mật khẩu gốc hoặc mã băm khi truyền tải qua JSON API.
 */
public class UserAccount {
    private long id;
    private String username;
    private String displayName;
    private String email;
    private String role;
    private long createdAt;
    private long lastLoginAt;
    private int loginCount;

    public UserAccount() {}

    public UserAccount(long id, String username, String displayName, String email,
                       String role, long createdAt, long lastLoginAt, int loginCount) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.email = email;
        this.role = role;
        this.createdAt = createdAt;
        this.lastLoginAt = lastLoginAt;
        this.loginCount = loginCount;
    }

    public long getId() { return id; }
    public String getUsername() { return username; }
    public String getDisplayName() { return displayName; }
    public String getEmail() { return email; }
    public String getRole() { return role; }
    public long getCreatedAt() { return createdAt; }
    public long getLastLoginAt() { return lastLoginAt; }
    public int getLoginCount() { return loginCount; }
}
