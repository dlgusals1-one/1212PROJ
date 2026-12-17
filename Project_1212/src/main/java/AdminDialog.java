import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class AdminDialog extends JDialog {
    private MemberDAO memberDAO;
    private PlusZoneDAO plusZoneDAO;
    private JTable table;
    private ZoneTableModel tableModel;
    private List<PlusSmokingZone> zoneList = new ArrayList<>();

    public AdminDialog(JFrame owner, MemberDAO memberDAO) {
        super(owner, "관리자 메뉴 - 등록된 흡연구역 관리", true);
        this.memberDAO = memberDAO;
        this.plusZoneDAO = new PlusZoneDAO();

        setSize(850, 450);
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout(10, 10));

        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 10));
        JButton approveBtn = new JButton("✔ 대기중인 구역 허가");
        JButton deleteZoneBtn = new JButton("🗑 장소 강제 삭제");
        JButton banUserBtn = new JButton("🚫 이 유저 차단 (모든 장소 동시 철거)");
        JButton refreshBtn = new JButton("🔄 새로고침");

        approveBtn.setForeground(new Color(20, 120, 40)); // 허가 버튼 초록색
        deleteZoneBtn.setForeground(new Color(200, 40, 40)); // 삭제 빨간색

        btnPanel.add(approveBtn);
        btnPanel.add(deleteZoneBtn);
        btnPanel.add(banUserBtn);
        btnPanel.add(refreshBtn);
        add(btnPanel, BorderLayout.NORTH);

        tableModel = new ZoneTableModel();
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(BorderFactory.createEmptyBorder(0, 10, 10, 10));
        add(scrollPane, BorderLayout.CENTER);
        approveBtn.addActionListener(e -> handleApprove());
        deleteZoneBtn.addActionListener(e -> handleDeleteZone());
        banUserBtn.addActionListener(e -> handleBanUser());
        refreshBtn.addActionListener(e -> loadData());

        loadData();
    }

    private void loadData() {
        zoneList = plusZoneDAO.findAllForAdmin();
        tableModel.fireTableDataChanged();
    }

    private PlusSmokingZone getSelectedZone() {
        int row = table.getSelectedRow();
        if (row == -1) {
            JOptionPane.showMessageDialog(this, "먼저 표에서 관리할 흡연구역을 마우스로 클릭해 주세요.");
            return null;
        }
        return zoneList.get(row);
    }

    private void handleApprove() {
        PlusSmokingZone z = getSelectedZone();
        if (z == null) return;

        if (z.getStatus().equals("ACTIVE")) {
            JOptionPane.showMessageDialog(this, "이미 허가되어 지도에 표시되고 있는 장소입니다.");
            return;
        }

        if (plusZoneDAO.approveZoneAdmin(z.getId())) {
            JOptionPane.showMessageDialog(this, "허가 완료! 이제 다른 유저들의 지도에도 나타납니다.");
            loadData();
        }
    }

    private void handleDeleteZone() {
        PlusSmokingZone z = getSelectedZone();
        if (z == null) return;

        int confirm = JOptionPane.showConfirmDialog(this, "정말로 이 흡연구역을 DB와 지도에서 영구 삭제하시겠습니까?", "삭제 확인", JOptionPane.YES_NO_OPTION);

        if (confirm == JOptionPane.YES_OPTION) {
            if (plusZoneDAO.deleteZoneAdmin(z.getId())) {
                JOptionPane.showMessageDialog(this, "DB 및 표에서 장소가 완전히 삭제되었습니다.");
                loadData();
            }
        }
    }

    private void handleBanUser() {
        PlusSmokingZone z = getSelectedZone();
        if (z == null) return;
        int confirm = JOptionPane.showConfirmDialog(this,
                z.getOwnerName() + " 님을 차단하고, 이 분이 올린 '모든 장소'를 영구 삭제할까요?\n(차단 시 장소도 DB에서 모두 소멸됩니다)",
                "차단 및 철거 확인", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm == JOptionPane.YES_OPTION) {
            if (memberDAO.banUser(z.getOwnerId())) {
                plusZoneDAO.deleteAllZonesByUser(z.getOwnerId());
                JOptionPane.showMessageDialog(this, z.getOwnerName() + " 님이 차단되었고 관련 장소가 모두 DB에서 삭제되었습니다.");
                loadData();
            } else {
                JOptionPane.showMessageDialog(this, "차단에 실패했습니다.");
            }
        }
    }
    private class ZoneTableModel extends AbstractTableModel {
        private final String[] columns = {"장소 번호", "장소 이름", "주소", "등록자", "현재 상태"};

        @Override
        public int getRowCount() { return zoneList.size(); }
        @Override
        public int getColumnCount() { return columns.length; }
        @Override
        public String getColumnName(int column) { return columns[column]; }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            PlusSmokingZone z = zoneList.get(rowIndex);
            switch (columnIndex) {
                case 0: return z.getId();
                case 1: return z.getName();
                case 2: return z.getAddress();
                case 3: return z.getOwnerName();
                case 4:
                    if ("PENDING".equals(z.getStatus())) return "⏳ 대기중";
                    if ("ACTIVE".equals(z.getStatus())) return "✔ 허가됨";
                    if ("REMOVED".equals(z.getStatus())) return "🗑 신고/철거됨";
                    return z.getStatus();
                default: return null;
            }
        }
    }
}