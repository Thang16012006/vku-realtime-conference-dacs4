package vn.vku.dacs4.client.ui;

import vn.vku.dacs4.client.network.LanDiscoveryClient;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * Hộp thoại Quét tự động Máy chủ và Phòng họp đang hoạt động trong mạng LAN (UDP Broadcast Discovery).
 */
public class LanDiscoveryDialog extends JDialog {

    public interface SelectionCallback {
        void onSelected(String serverIp, int httpPort, String roomIdOrNull);
    }

    private final SelectionCallback callback;
    private DefaultTableModel serverModel;
    private JTable serverTable;
    private DefaultTableModel roomModel;
    private JTable roomTable;
    private JLabel lblStatus;
    private JButton btnRescan;
    private JButton btnSelect;

    private List<LanDiscoveryClient.DiscoveredServer> discoveredServers = new ArrayList<>();

    public LanDiscoveryDialog(JFrame parent, SelectionCallback callback) {
        super(parent, "Quét Máy chủ Hội thảo trong mạng LAN (UDP Broadcast)", true);
        this.callback = callback;
        initUI();
        startScan();
    }

    private void initUI() {
        setSize(680, 470);
        setLocationRelativeTo(getOwner());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(new Color(15, 23, 42));
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        // Header
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel lblTitle = new JLabel("📡 Tự động dò tìm Máy chủ VKU trong mạng LAN (UDP Broadcast :9998)");
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblTitle.setForeground(new Color(56, 189, 248));

        lblStatus = new JLabel("Đang phát gói tin UDP Broadcast...");
        lblStatus.setFont(new Font("Segoe UI", Font.ITALIC, 12));
        lblStatus.setForeground(new Color(148, 163, 184));

        top.add(lblTitle, BorderLayout.NORTH);
        top.add(lblStatus, BorderLayout.SOUTH);
        root.add(top, BorderLayout.NORTH);

        // Center: Bảng Server trên + Bảng Phòng họp của Server được chọn bên dưới
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        split.setResizeWeight(0.55);
        split.setBorder(null);

        serverModel = new DefaultTableModel(
                new String[]{"Địa chỉ IP", "Tên Máy chủ", "HTTP / TCP / UDP", "Phòng", "Client", "Ping"}, 0
        ) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        serverTable = new JTable(serverModel);
        styleTable(serverTable);
        serverTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        serverTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                populateRoomsForSelectedServer();
            }
        });
        serverTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    confirmSelection(false);
                }
            }
        });

        JPanel serverPanel = new JPanel(new BorderLayout(0, 4));
        serverPanel.setOpaque(false);
        JLabel lblSrv = new JLabel("1. Danh sách Máy chủ tìm thấy:");
        lblSrv.setForeground(Color.WHITE);
        lblSrv.setFont(new Font("Segoe UI", Font.BOLD, 12));
        serverPanel.add(lblSrv, BorderLayout.NORTH);
        serverPanel.add(new JScrollPane(serverTable), BorderLayout.CENTER);

        roomModel = new DefaultTableModel(
                new String[]{"Mã phòng (ID)", "Tên phòng hội thảo", "Thành viên", "Bảo mật PIN"}, 0
        ) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        roomTable = new JTable(roomModel);
        styleTable(roomTable);
        roomTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        roomTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    confirmSelection(true);
                }
            }
        });

        JPanel roomPanel = new JPanel(new BorderLayout(0, 4));
        roomPanel.setOpaque(false);
        JLabel lblRm = new JLabel("2. Phòng họp đang mở trên Máy chủ đã chọn (Nhấp đúp để tự điền Mã phòng):");
        lblRm.setForeground(Color.WHITE);
        lblRm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        roomPanel.add(lblRm, BorderLayout.NORTH);
        roomPanel.add(new JScrollPane(roomTable), BorderLayout.CENTER);

        split.setTopComponent(serverPanel);
        split.setBottomComponent(roomPanel);
        root.add(split, BorderLayout.CENTER);

        // Bottom buttons
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        bottom.setOpaque(false);

        btnRescan = new JButton("🔄 Quét lại");
        btnRescan.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnRescan.addActionListener(e -> startScan());

        btnSelect = new JButton("✅ Chọn Máy chủ / Phòng này");
        btnSelect.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnSelect.setBackground(new Color(34, 197, 94));
        btnSelect.setForeground(Color.WHITE);
        btnSelect.addActionListener(e -> confirmSelection(roomTable.getSelectedRow() >= 0));

        JButton btnClose = new JButton("Đóng");
        btnClose.addActionListener(e -> dispose());

        bottom.add(btnRescan);
        bottom.add(btnSelect);
        bottom.add(btnClose);
        root.add(bottom, BorderLayout.SOUTH);

        setContentPane(root);
    }

    private void styleTable(JTable table) {
        table.setRowHeight(26);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setBackground(new Color(30, 41, 59));
        table.setForeground(Color.WHITE);
        table.setSelectionBackground(new Color(79, 70, 229));
        table.setSelectionForeground(Color.WHITE);
        table.setGridColor(new Color(51, 65, 85));
    }

    private void startScan() {
        btnRescan.setEnabled(false);
        btnSelect.setEnabled(false);
        serverModel.setRowCount(0);
        roomModel.setRowCount(0);
        lblStatus.setText("⏳ Đang phát gói tin UDP Broadcast tới toàn bộ mạng LAN (1.2 giây)...");
        lblStatus.setForeground(new Color(245, 158, 11));

        new Thread(() -> {
            List<LanDiscoveryClient.DiscoveredServer> list = LanDiscoveryClient.discoverServers(1200);
            SwingUtilities.invokeLater(() -> {
                discoveredServers = list;
                serverModel.setRowCount(0);
                for (LanDiscoveryClient.DiscoveredServer srv : list) {
                    serverModel.addRow(new Object[]{
                            srv.serverIp,
                            srv.serverName,
                            srv.httpPort + " / " + srv.tcpPort + " / " + srv.udpPort,
                            srv.activeRooms,
                            srv.totalClients,
                            srv.rttMs + " ms"
                    });
                }

                btnRescan.setEnabled(true);
                if (list.isEmpty()) {
                    lblStatus.setText("⚠ Không tìm thấy máy chủ nào trong mạng LAN. Hãy kiểm tra Server đã bật hoặc tường lửa UDP 9998.");
                    lblStatus.setForeground(new Color(239, 68, 68));
                } else {
                    lblStatus.setText("✅ Đã tìm thấy " + list.size() + " máy chủ VKU đang hoạt động!");
                    lblStatus.setForeground(new Color(34, 197, 94));
                    serverTable.setRowSelectionInterval(0, 0);
                    populateRoomsForSelectedServer();
                    btnSelect.setEnabled(true);
                }
            });
        }, "Lan-Scan-Worker").start();
    }

    private void populateRoomsForSelectedServer() {
        roomModel.setRowCount(0);
        int idx = serverTable.getSelectedRow();
        if (idx < 0 || idx >= discoveredServers.size()) return;

        LanDiscoveryClient.DiscoveredServer srv = discoveredServers.get(idx);
        for (LanDiscoveryClient.DiscoveredRoom r : srv.rooms) {
            roomModel.addRow(new Object[]{
                    r.roomId,
                    r.roomName,
                    r.participantCount + " / " + r.maxParticipants,
                    r.hasPin ? "🔒 Có PIN" : "🔓 Mở tự do"
            });
        }
    }

    private void confirmSelection(boolean includeRoom) {
        int sIdx = serverTable.getSelectedRow();
        if (sIdx < 0 || sIdx >= discoveredServers.size()) return;

        LanDiscoveryClient.DiscoveredServer srv = discoveredServers.get(sIdx);
        String chosenRoomId = null;
        if (includeRoom) {
            int rIdx = roomTable.getSelectedRow();
            if (rIdx >= 0 && rIdx < srv.rooms.size()) {
                chosenRoomId = srv.rooms.get(rIdx).roomId;
            }
        }
        if (callback != null) {
            callback.onSelected(srv.serverIp, srv.httpPort, chosenRoomId);
        }
        dispose();
    }
}
