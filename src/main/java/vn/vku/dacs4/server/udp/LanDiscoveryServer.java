package vn.vku.dacs4.server.udp;

import vn.vku.dacs4.common.Constants;
import vn.vku.dacs4.common.model.Room;
import vn.vku.dacs4.common.protocol.JsonUtils;
import vn.vku.dacs4.server.core.ConferenceServer;
import vn.vku.dacs4.server.core.RoomManager;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dịch vụ tự động quảng bá và phản hồi dò tìm Máy chủ trong mạng LAN qua UDP Broadcast.
 * Lắng nghe gói tin UDP Broadcast trên cổng 9998 (mặc định) và phản hồi thông tin máy chủ + danh sách phòng họp.
 */
public class LanDiscoveryServer {
    private static final Logger LOGGER = Logger.getLogger(LanDiscoveryServer.class.getName());

    private final int discoveryPort;
    private final RoomManager roomManager;
    private final ConferenceServer conferenceServer;

    private DatagramSocket socket;
    private Thread listenThread;
    private volatile boolean isRunning = false;

    public LanDiscoveryServer(int discoveryPort, RoomManager roomManager, ConferenceServer conferenceServer) {
        this.discoveryPort = discoveryPort;
        this.roomManager = roomManager;
        this.conferenceServer = conferenceServer;
    }

    public synchronized void start() throws SocketException {
        if (isRunning) return;

        socket = new DatagramSocket(null);
        socket.setReuseAddress(true);
        socket.setBroadcast(true);
        socket.bind(new InetSocketAddress("0.0.0.0", discoveryPort));

        isRunning = true;
        listenThread = new Thread(this::listenLoop, "Udp-Lan-Discovery");
        listenThread.setDaemon(true);
        listenThread.start();
        LOGGER.info("LAN Discovery Server (UDP Broadcast) đang lắng nghe trên cổng: " + discoveryPort);
    }

    public synchronized void stop() {
        isRunning = false;
        if (socket != null && !socket.isClosed()) {
            socket.close();
            socket = null;
        }
        LOGGER.info("LAN Discovery Server đã dừng.");
    }

    private void listenLoop() {
        byte[] buffer = new byte[1024];

        while (isRunning && socket != null && !socket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);

                String msg = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8).trim();
                if (msg.startsWith(Constants.DISCOVERY_REQUEST_MAGIC)) {
                    sendDiscoveryResponse(packet.getAddress(), packet.getPort());
                }
            } catch (SocketException e) {
                if (!isRunning) break;
            } catch (Exception e) {
                if (!isRunning) break;
                LOGGER.log(Level.FINE, "Lỗi xử lý gói tin LAN Discovery", e);
            }
        }
    }

    private void sendDiscoveryResponse(InetAddress clientAddr, int clientPort) {
        try {
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("serverName", getLocalHostDisplayName());
            info.put("httpPort", conferenceServer.getHttpPort());
            info.put("tcpPort", conferenceServer.getTcpPort());
            info.put("udpPort", conferenceServer.getUdpPort());
            info.put("activeRooms", roomManager.getAllRooms().size());
            info.put("totalClients", roomManager.getTotalClientsCount());
            info.put("version", Constants.APP_VERSION);

            List<Map<String, Object>> roomsSummary = new ArrayList<>();
            for (Room r : roomManager.getAllRooms()) {
                Map<String, Object> rMap = new LinkedHashMap<>();
                rMap.put("roomId", r.getRoomId());
                rMap.put("roomName", r.getRoomName());
                rMap.put("participantCount", r.getParticipantCount());
                rMap.put("maxParticipants", r.getMaxParticipants());
                rMap.put("hasPin", r.getRoomPin() != null && !r.getRoomPin().isEmpty());
                roomsSummary.add(rMap);
            }
            info.put("rooms", roomsSummary);

            String responseStr = Constants.DISCOVERY_RESPONSE_PREFIX + JsonUtils.toJson(info);
            byte[] responseBytes = responseStr.getBytes(StandardCharsets.UTF_8);

            DatagramPacket outPacket = new DatagramPacket(responseBytes, responseBytes.length, clientAddr, clientPort);
            socket.send(outPacket);
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Không thể gửi phản hồi LAN Discovery", e);
        }
    }

    private String getLocalHostDisplayName() {
        try {
            return "VKU Server (" + InetAddress.getLocalHost().getHostName() + ")";
        } catch (Exception e) {
            return "VKU Conference Server";
        }
    }
}
