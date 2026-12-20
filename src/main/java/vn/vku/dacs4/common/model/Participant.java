package vn.vku.dacs4.common.model;

import java.io.Serializable;
import java.net.InetAddress;

/**
 * Đại diện cho một người tham gia (Participant) trong phòng hội thảo.
 * Chứa thông tin định danh, trạng thái thiết bị ngoại vi và thông tin kết nối mạng.
 */
public class Participant implements Serializable {
    private static final long serialVersionUID = 1L;

    private String userId;
    private String displayName;
    private String clientIp;
    private int tcpPort;
    private int udpPort;
    private boolean isHost;
    private boolean isMicMuted;
    private boolean isCamMuted;
    private String countryCode; // Mã quốc gia (VN, US, JP, KR, ...)
    private long joinedAt;

    public Participant() {
    }

    public Participant(String userId, String displayName, String clientIp, int tcpPort, int udpPort, boolean isHost, String countryCode) {
        this.userId = userId;
        this.displayName = displayName;
        this.clientIp = clientIp;
        this.tcpPort = tcpPort;
        this.udpPort = udpPort;
        this.isHost = isHost;
        this.isMicMuted = false;
        this.isCamMuted = false;
        this.countryCode = (countryCode == null || countryCode.isBlank()) ? "VN" : countryCode.toUpperCase();
        this.joinedAt = System.currentTimeMillis();
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getClientIp() {
        return clientIp;
    }

    public void setClientIp(String clientIp) {
        this.clientIp = clientIp;
    }

    public int getTcpPort() {
        return tcpPort;
    }

    public void setTcpPort(int tcpPort) {
        this.tcpPort = tcpPort;
    }

    public int getUdpPort() {
        return udpPort;
    }

    public void setUdpPort(int udpPort) {
        this.udpPort = udpPort;
    }

    public boolean isHost() {
        return isHost;
    }

    public void setHost(boolean host) {
        isHost = host;
    }

    public boolean isMicMuted() {
        return isMicMuted;
    }

    public void setMicMuted(boolean micMuted) {
        isMicMuted = micMuted;
    }

    public boolean isCamMuted() {
        return isCamMuted;
    }

    public void setCamMuted(boolean camMuted) {
        isCamMuted = camMuted;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public void setCountryCode(String countryCode) {
        this.countryCode = countryCode;
    }

    public long getJoinedAt() {
        return joinedAt;
    }

    public void setJoinedAt(long joinedAt) {
        this.joinedAt = joinedAt;
    }

    @Override
    public String toString() {
        return displayName + (isHost ? " (Chủ tọa)" : "") + " [" + countryCode + "]";
    }
}
