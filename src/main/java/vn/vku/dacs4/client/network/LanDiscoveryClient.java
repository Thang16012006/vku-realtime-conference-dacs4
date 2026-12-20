package vn.vku.dacs4.client.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import vn.vku.dacs4.common.Config;
import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.protocol.JsonUtils;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Công cụ quét tự động các Máy chủ Hội thảo VKU đang chạy trong cùng mạng LAN qua UDP Broadcast.
 */
public class LanDiscoveryClient {

    public static class DiscoveredRoom {
        public final String roomId;
        public final String roomName;
        public final int participantCount;
        public final int maxParticipants;
        public final boolean hasPin;

        public DiscoveredRoom(String roomId, String roomName, int participantCount, int maxParticipants, boolean hasPin) {
            this.roomId = roomId;
            this.roomName = roomName;
            this.participantCount = participantCount;
            this.maxParticipants = maxParticipants;
            this.hasPin = hasPin;
        }
    }

    public static class DiscoveredServer {
        public final String serverIp;
        public final String serverName;
        public final int httpPort;
        public final int tcpPort;
        public final int udpPort;
        public final int activeRooms;
        public final int totalClients;
        public final long rttMs;
        public final List<DiscoveredRoom> rooms;

        public DiscoveredServer(String serverIp, String serverName, int httpPort, int tcpPort, int udpPort,
                                int activeRooms, int totalClients, long rttMs, List<DiscoveredRoom> rooms) {
            this.serverIp = serverIp;
            this.serverName = serverName;
            this.httpPort = httpPort;
            this.tcpPort = tcpPort;
            this.udpPort = udpPort;
            this.activeRooms = activeRooms;
            this.totalClients = totalClients;
            this.rttMs = rttMs;
            this.rooms = rooms;
        }
    }

    /**
     * Phát gói tin UDP Broadcast ra toàn bộ card mạng đang hoạt động và thu thập phản hồi trong timeoutMs.
     */
    public static List<DiscoveredServer> discoverServers(int timeoutMs) {
        int discoveryPort = Config.getDiscoveryPort();
        Map<String, DiscoveredServer> found = new LinkedHashMap<>();

        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            socket.setSoTimeout(300);

            byte[] reqData = Constants.DISCOVERY_REQUEST_MAGIC.getBytes(StandardCharsets.UTF_8);
            long startTime = System.currentTimeMillis();

            // 1. Gửi tới địa chỉ Broadcast toàn cục 255.255.255.255
            trySend(socket, reqData, InetAddress.getByName("255.255.255.255"), discoveryPort);

            // 2. Gửi tới địa chỉ Broadcast riêng của từng card mạng LAN/Wi-Fi đang bật
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface nif = interfaces.nextElement();
                try {
                    if (nif.isLoopback() || !nif.isUp()) continue;
                    for (InterfaceAddress ifAddr : nif.getInterfaceAddresses()) {
                        InetAddress broadcast = ifAddr.getBroadcast();
                        if (broadcast != null) {
                            trySend(socket, reqData, broadcast, discoveryPort);
                        }
                    }
                } catch (Exception ignored) {}
            }

            // 3. Gửi thêm tới localhost (127.0.0.1) để hỗ trợ demo trên cùng 1 máy tính
            trySend(socket, reqData, InetAddress.getByName("127.0.0.1"), discoveryPort);

            // 4. Lắng nghe phản hồi trong khoảng timeoutMs
            byte[] recvBuf = new byte[4096];
            long deadline = startTime + Math.max(500, timeoutMs);

            while (System.currentTimeMillis() < deadline) {
                try {
                    DatagramPacket respPacket = new DatagramPacket(recvBuf, recvBuf.length);
                    socket.receive(respPacket);
                    long rtt = Math.max(1, System.currentTimeMillis() - startTime);

                    String respStr = new String(respPacket.getData(), 0, respPacket.getLength(), StandardCharsets.UTF_8).trim();
                    if (!respStr.startsWith(Constants.DISCOVERY_RESPONSE_PREFIX)) continue;

                    String jsonPart = respStr.substring(Constants.DISCOVERY_RESPONSE_PREFIX.length());
                    JsonObject obj = JsonUtils.fromJson(jsonPart, JsonObject.class);
                    if (obj == null) continue;

                    String ip = respPacket.getAddress().getHostAddress();
                    int httpPort = obj.has("httpPort") ? obj.get("httpPort").getAsInt() : Constants.DEFAULT_HTTP_PORT;
                    int tcpPort = obj.has("tcpPort") ? obj.get("tcpPort").getAsInt() : Constants.DEFAULT_TCP_PORT;
                    int udpPort = obj.has("udpPort") ? obj.get("udpPort").getAsInt() : Constants.DEFAULT_UDP_PORT;
                    String serverName = obj.has("serverName") ? obj.get("serverName").getAsString() : "VKU Server";
                    int activeRooms = obj.has("activeRooms") ? obj.get("activeRooms").getAsInt() : 0;
                    int totalClients = obj.has("totalClients") ? obj.get("totalClients").getAsInt() : 0;

                    List<DiscoveredRoom> rooms = new ArrayList<>();
                    if (obj.has("rooms") && obj.get("rooms").isJsonArray()) {
                        JsonArray arr = obj.getAsJsonArray("rooms");
                        for (JsonElement el : arr) {
                            JsonObject rObj = el.getAsJsonObject();
                            rooms.add(new DiscoveredRoom(
                                    rObj.get("roomId").getAsString(),
                                    rObj.get("roomName").getAsString(),
                                    rObj.get("participantCount").getAsInt(),
                                    rObj.get("maxParticipants").getAsInt(),
                                    rObj.has("hasPin") && rObj.get("hasPin").getAsBoolean()
                            ));
                        }
                    }

                    String key = ip + ":" + httpPort;
                    // Ưu tiên giữ địa chỉ LAN thật thay vì 127.0.0.1 nếu cả 2 cùng trả về 1 server
                    found.putIfAbsent(key, new DiscoveredServer(ip, serverName, httpPort, tcpPort, udpPort, activeRooms, totalClients, rtt, rooms));
                } catch (SocketTimeoutException ignored) {
                    // Tiếp tục vòng lặp tới deadline
                }
            }
        } catch (Exception ignored) {
        }

        // Nếu phát hiện cả IP LAN thật và 127.0.0.1 có cùng serverName + httpPort, đưa IP LAN lên trước
        List<DiscoveredServer> result = new ArrayList<>(found.values());
        result.sort((a, b) -> {
            boolean aLocal = "127.0.0.1".equals(a.serverIp);
            boolean bLocal = "127.0.0.1".equals(b.serverIp);
            if (aLocal != bLocal) return aLocal ? 1 : -1;
            return Long.compare(a.rttMs, b.rttMs);
        });
        return result;
    }

    private static void trySend(DatagramSocket socket, byte[] data, InetAddress addr, int port) {
        try {
            DatagramPacket packet = new DatagramPacket(data, data.length, addr, port);
            socket.send(packet);
        } catch (Exception ignored) {}
    }
}
