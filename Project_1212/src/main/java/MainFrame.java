import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

public class MainFrame extends JFrame {

    private JTextField searchField = new JTextField();
    private JButton searchButton = new JButton("🔍");

    private JButton adminButton = new RoundedButton("회원 관리");
    private JButton addZoneButton = new RoundedButton("흡연구역 추가");

    private JButton loginButton = new JButton("로그인") {
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (getModel().isRollover()) g2.setColor(new Color(240, 242, 245, 230));
            else g2.setColor(new Color(255, 255, 255, 220));

            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 40, 40);
            g2.setColor(new Color(206, 214, 224));
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 40, 40);
            g2.dispose();
            super.paintComponent(g);
        }
    };

    private JLabel statusLabel = new JLabel("서울 지도를 둘러보거나, 장소를 검색해 보세요.");

    private DefaultTableModel tableModel;
    private JTable resultTable;
    private JScrollPane tableScrollPane;
    private List<CigaPlace> currentSearchResults = new ArrayList<>();

    private MapPanel mapPanel = new MapPanel();
    private ZoneDAO dao = new ZoneDAO();
    private PlusZoneDAO plusDao = new PlusZoneDAO();
    private KakaoLocalApi api = new KakaoLocalApi();
    private MemberDAO memberDAO = new MemberDAO();

    private Member loginMember = null;
    private CigaPlace lastMe = null;
    private JLayeredPane layeredPane;

    public MainFrame() {
        super("시가존 - 가까운 흡연구역 찾기");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1200, 750);
        setLocationRelativeTo(null);

        mapPanel.setReportListener(zone -> {
            if (loginMember == null) {
                JOptionPane.showMessageDialog(this, "신고 기능을 사용하려면 먼저 로그인해 주세요.");
                return;
            }
            if (!(zone instanceof PlusSmokingZone)) {
                JOptionPane.showMessageDialog(this, "사용자가 직접 등록한 장소만 신고할 수 있습니다.");
                return;
            }

            PlusSmokingZone pz = (PlusSmokingZone) zone;
            boolean alreadyReported = plusDao.hasReported(pz.getId(), loginMember.getId());

            if (alreadyReported) {
                int confirm = JOptionPane.showConfirmDialog(this,
                        "이 장소에 대한 허위/오류 신고를 취소하시겠습니까?", "신고 취소", JOptionPane.YES_NO_OPTION);
                if (confirm == JOptionPane.YES_OPTION) {
                    if (plusDao.cancelReport(pz.getId(), loginMember.getId())) {
                        JOptionPane.showMessageDialog(this, "신고가 취소되었습니다.");
                        refreshMap();
                        mapPanel.hideBubble();
                    } else {
                        JOptionPane.showMessageDialog(this, "신고 취소 중 오류가 발생했습니다.");
                    }
                }
            } else {
                int confirm = JOptionPane.showConfirmDialog(this,
                        "정말로 이 장소('" + pz.getName() + "')를 없는 장소나 오류로 신고하시겠습니까?\n여러 명이 신고하면 철거되며, 등록자에게 경고가 갑니다.",
                        "신고 확인", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (confirm == JOptionPane.YES_OPTION) {
                    PlusZoneDAO.ReportResult res = plusDao.report(pz.getId(), loginMember);
                    switch (res) {
                        case REPORTED:
                            JOptionPane.showMessageDialog(this, "신고가 정상적으로 접수되었습니다. 감사합니다!");
                            refreshMap();
                            mapPanel.hideBubble();
                            break;
                        case REMOVED:
                            JOptionPane.showMessageDialog(this, "신고가 한계치에 달해, 해당 장소가 지도에서 즉시 철거되었습니다!");
                            refreshMap();
                            mapPanel.hideBubble();
                            break;
                        case OWN_ZONE:
                            JOptionPane.showMessageDialog(this, "본인이 직접 등록한 장소는 신고할 수 없습니다.");
                            break;
                        case NOT_FOUND:
                            JOptionPane.showMessageDialog(this, "이미 철거되었거나 존재하지 않는 장소입니다.");
                            refreshMap();
                            mapPanel.hideBubble();
                            break;
                        default:
                            JOptionPane.showMessageDialog(this, "신고 처리 중 오류가 발생했습니다. 잠시 후 다시 시도해주세요.");
                    }
                }
            }
        });

        JPanel leftSidebar = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(255, 255, 255, 230));
                g2.fillRoundRect(0, 0, getWidth() + 20, getHeight(), 25, 25);
                g2.setColor(new Color(210, 215, 220, 200));
                g2.drawRoundRect(0, 0, getWidth(), getHeight() - 1, 25, 25);
                g2.dispose();
            }
        };
        leftSidebar.setPreferredSize(new Dimension(360, 0));
        leftSidebar.setOpaque(false);
        leftSidebar.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 5));

        JPanel headerPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(51, 102, 255, 230));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20);
                g2.dispose();
            }
        };
        headerPanel.setLayout(new BoxLayout(headerPanel, BoxLayout.Y_AXIS));
        headerPanel.setOpaque(false);
        headerPanel.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));

        JLabel titleLabel = new JLabel("CigaZone");
        titleLabel.setFont(new Font("Arial", Font.BOLD, 26));
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel searchWrapper = new JPanel(new BorderLayout(5, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(255, 255, 255, 245));
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 40, 40);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        searchWrapper.setOpaque(false);
        searchWrapper.setMaximumSize(new Dimension(320, 45));
        searchWrapper.setPreferredSize(new Dimension(320, 45));

        searchField.setFont(new Font("맑은 고딕", Font.PLAIN, 15));
        searchField.setForeground(new Color(47, 53, 66));
        searchField.setOpaque(false);
        searchField.setBorder(BorderFactory.createEmptyBorder(5, 15, 5, 0));

        searchButton.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 16));
        searchButton.setForeground(new Color(100, 100, 100));
        searchButton.setContentAreaFilled(false);
        searchButton.setBorderPainted(false);
        searchButton.setFocusPainted(false);
        searchButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        searchButton.setBorder(BorderFactory.createEmptyBorder(5, 0, 5, 15));

        searchWrapper.add(searchField, BorderLayout.CENTER);
        searchWrapper.add(searchButton, BorderLayout.EAST);

        headerPanel.add(titleLabel);
        headerPanel.add(Box.createVerticalStrut(15));
        headerPanel.add(searchWrapper);

        adminButton.addActionListener(e -> new AdminDialog(this, memberDAO).setVisible(true));

        String[] columnNames = {"장소명", "거리", "구분"};
        tableModel = new DefaultTableModel(columnNames, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        resultTable = new JTable(tableModel);
        resultTable.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        resultTable.setRowHeight(32);
        resultTable.setShowHorizontalLines(true);
        resultTable.setGridColor(new Color(240, 242, 245));
        resultTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        resultTable.setSelectionBackground(new Color(230, 240, 255));
        resultTable.setSelectionForeground(new Color(51, 102, 255));
        resultTable.setCursor(new Cursor(Cursor.HAND_CURSOR));

        resultTable.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);

        resultTable.getTableHeader().setFont(new Font("맑은 고딕", Font.BOLD, 12));
        resultTable.getTableHeader().setBackground(new Color(245, 247, 250));
        resultTable.getTableHeader().setForeground(new Color(87, 96, 111));
        resultTable.getTableHeader().setReorderingAllowed(false);

        resultTable.getColumnModel().getColumn(0).setPreferredWidth(170);
        resultTable.getColumnModel().getColumn(1).setPreferredWidth(65);
        resultTable.getColumnModel().getColumn(2).setPreferredWidth(65);

        DefaultTableCellRenderer centerRenderer = new DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(JLabel.CENTER);
        resultTable.getColumnModel().getColumn(1).setCellRenderer(centerRenderer);
        resultTable.getColumnModel().getColumn(2).setCellRenderer(centerRenderer);

        resultTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int selectedRow = resultTable.getSelectedRow();
                if (selectedRow >= 0 && selectedRow < currentSearchResults.size()) {
                    CigaPlace target = currentSearchResults.get(selectedRow);
                    mapPanel.focusOnZone(target);
                }
            }
        });

        tableScrollPane = new JScrollPane(resultTable);
        tableScrollPane.setBorder(BorderFactory.createEmptyBorder(5, 0, 5, 0));
        tableScrollPane.setOpaque(false);
        tableScrollPane.getViewport().setOpaque(false);
        tableScrollPane.setVisible(false);

        JPanel centerContainer = new JPanel(new BorderLayout());
        centerContainer.setOpaque(false);
        centerContainer.add(tableScrollPane, BorderLayout.CENTER);

        statusLabel.setOpaque(true);
        statusLabel.setBackground(new Color(245, 247, 246, 220));
        statusLabel.setForeground(new Color(116, 125, 140));
        statusLabel.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        statusLabel.setBorder(BorderFactory.createEmptyBorder(12, 15, 12, 15));

        leftSidebar.add(headerPanel, BorderLayout.NORTH);
        leftSidebar.add(centerContainer, BorderLayout.CENTER);
        leftSidebar.add(statusLabel, BorderLayout.SOUTH);

        loginButton.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        loginButton.setForeground(new Color(47, 53, 66));
        loginButton.setContentAreaFilled(false);
        loginButton.setBorderPainted(false);
        loginButton.setFocusPainted(false);
        loginButton.setMargin(new Insets(0, 0, 0, 0));
        loginButton.setCursor(new Cursor(Cursor.HAND_CURSOR));

        layeredPane = new JLayeredPane();
        layeredPane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                layoutFloatingButtons();
            }
        });

        layeredPane.add(mapPanel, Integer.valueOf(0));
        layeredPane.add(loginButton, Integer.valueOf(1));
        layeredPane.add(adminButton, Integer.valueOf(1));
        layeredPane.add(addZoneButton, Integer.valueOf(1));

        setLayout(new BorderLayout());
        add(leftSidebar, BorderLayout.WEST);
        add(layeredPane, BorderLayout.CENTER);

        searchButton.addActionListener(e -> search());
        searchField.addActionListener(e -> search());
        addZoneButton.addActionListener(e -> onAddZoneButton());
        loginButton.addActionListener(e -> onLoginButton());
        mapPanel.setRefreshListener(this::refreshMap);

        new Timer(10000, e -> refreshLoginMember()).start();
        updateLoginUi();
    }

    private void showResults(List<CigaPlace> results, double lat, double lon) {
        currentSearchResults = results;
        tableModel.setRowCount(0);
        for (CigaPlace z : results) {
            tableModel.addRow(new Object[]{z.getName(), Math.round(z.distanceFrom(lat, lon)) + "m", z.getTypeName()});
        }
        tableScrollPane.setVisible(!results.isEmpty());
    }

    private void refreshMap() {
        if (lastMe == null) {
            statusLabel.setText("먼저 장소를 검색해야 지도를 새로고침할 수 있어요.");
            return;
        }
        double lat = lastMe.getLatitude(), lon = lastMe.getLongitude();
        List<CigaPlace> zones = loadZones(lat, lon);
        showResults(zones, lat, lon);   // 표도 같이 새로고침
        mapPanel.updateZones(zones);
        statusLabel.setText("지도 데이터를 최신 상태로 새로고침 했습니다!");
    }

    private void onLoginButton() {
        if (loginMember != null) {
            loginMember = null;
            mapPanel.cancelPicking();
            updateLoginUi();
            statusLabel.setText("로그아웃했어요.");
            return;
        }
        LoginDialog dialog = new LoginDialog(this, memberDAO);
        dialog.setVisible(true);
        Member m = dialog.getLoggedIn();
        if (m != null) {
            loginMember = m;
            updateLoginUi();
            statusLabel.setText(m.getUsername() + "님, 환영해요!");
        }
    }

    private void updateLoginUi() {
        mapPanel.setLoginMember(loginMember);

        if (loginMember == null) {
            loginButton.setText("로그인");
            loginButton.setToolTipText("로그인");
            adminButton.setVisible(false);
            addZoneButton.setVisible(false);
        } else {
            String text = loginMember.getUsername() + "님";
            if (loginMember.isBanned()) text += " (추가 불가)";
            if (loginMember.isAdmin()) {
                text = "[관리자] " + text;
                adminButton.setVisible(true);
            } else {
                adminButton.setVisible(false);
            }
            addZoneButton.setVisible(true);

            loginButton.setText(text);
            loginButton.setToolTipText("클릭 시 로그아웃");
        }

        layoutFloatingButtons();
    }

    private void layoutFloatingButtons() {
        if (layeredPane == null) return;
        int w = layeredPane.getWidth();
        int h = layeredPane.getHeight();
        mapPanel.setBounds(0, 0, w, h);

        FontMetrics fm = loginButton.getFontMetrics(loginButton.getFont());
        int loginBtnWidth = Math.max(80, fm.stringWidth(loginButton.getText()) + 35);
        loginButton.setBounds(w - loginBtnWidth - 15, 15, loginBtnWidth, 45);

        int btnY = h - 105;
        adminButton.setBounds(w - 240, btnY, 110, 38);
        addZoneButton.setBounds(w - 125, btnY, 120, 38);
        loginButton.repaint();
    }

    private void refreshLoginMember() {
        if (loginMember == null) return;
        Member fresh = memberDAO.findById(loginMember.getId());
        if (fresh == null) return;
        boolean warningIncreased = fresh.getWarningCount() > loginMember.getWarningCount();
        loginMember = fresh;
        updateLoginUi();
        if (warningIncreased) {
            statusLabel.setText("추가한 흡연구역이 신고되어 경고가 늘었어요. (경고 "
                    + fresh.getWarningCount() + "/" + Member.MAX_WARNINGS + ")");
        }
    }

    private List<CigaPlace> loadZones(double lat, double lon) {
        List<CigaPlace> all = new ArrayList<>();
        all.addAll(dao.findNearest(lat, lon));
        all.addAll(plusDao.findNearest(lat, lon));
        all.sort((a, b) -> Double.compare(a.distanceFrom(lat, lon), b.distanceFrom(lat, lon)));
        return all;
    }

    private void search() {
        refreshLoginMember();
        String place = searchField.getText().trim();
        if (place.isEmpty()) {
            statusLabel.setText("장소를 입력해 주세요.");
            return;
        }

        double[] pos = api.searchCoord(place);
        if (pos == null) {
            statusLabel.setText("'" + place + "'을(를) 찾지 못했어요.");
            tableScrollPane.setVisible(false);
            return;
        }

        SearchPlaceBU me = new SearchPlaceBU(place, pos[0], pos[1]);
        lastMe = me;
        List<CigaPlace> results = loadZones(pos[0], pos[1]);
        showResults(results, pos[0], pos[1]);
        mapPanel.setData(me, results);

        if (results.isEmpty()) {
            statusLabel.setText("저장된 흡연구역이 없어요.");
            return;
        }

        double d = results.get(0).distanceFrom(pos[0], pos[1]);
        if (d > 5000) {
            statusLabel.setText("'" + place + "'에서 가장 가까운 흡연구역이 약 "
                    + Math.round(d / 100) / 10.0 + "km 떨어져 있어요.");
        } else {
            statusLabel.setText("표에서 흡연구역을 선택하면 해당 위치로 지도가 이동합니다.");
        }
    }

    private void onAddZoneButton() {
        if (mapPanel.isPicking()) {
            mapPanel.cancelPicking();
            statusLabel.setText("추가를 취소했어요.");
            return;
        }
        if (loginMember == null) {
            statusLabel.setText("흡연구역을 추가하려면 먼저 로그인해 주세요.");
            return;
        }
        refreshLoginMember();
        if (loginMember.isBanned()) {
            statusLabel.setText("경고가 " + Member.MAX_WARNINGS + "번 쌓여서 더 이상 추가할 수 없어요.");
            return;
        }

        statusLabel.setText("지도에서 흡연구역이 있는 위치를 클릭하세요. (먼저 확대하면 더 정확해요)");
        mapPanel.startPicking(pos -> askAndAdd(pos[0], pos[1]));
    }

    private void askAndAdd(double lat, double lon) {
        mapPanel.setTempPin(new double[]{lat, lon});
        try {
            JTextField nameField = new JTextField(22);
            JTextField addressField = new JTextField(22);

            JPanel form = new JPanel(new GridLayout(0, 1, 5, 5));
            form.add(new JLabel("장소 이름 (예: ○○빌딩 뒤편 흡연구역)"));
            form.add(nameField);
            form.add(new JLabel("주소 (모르면 비워 두세요)"));
            form.add(addressField);
            form.add(new JLabel("※ 관리자의 허가를 받아야 지도에 정식으로 표시됩니다."));

            int choice = JOptionPane.showConfirmDialog(this, form, "흡연구역 추가",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (choice != JOptionPane.OK_OPTION) {
                statusLabel.setText("추가를 취소했어요.");
                return;
            }

            String name = nameField.getText().trim();
            String address = addressField.getText().trim();
            if (name.isEmpty()) {
                statusLabel.setText("장소 이름을 입력해야 추가할 수 있어요.");
                return;
            }
            if (name.length() > 50 || address.length() > 100) {
                statusLabel.setText("이름은 50글자, 주소는 100글자까지만 쓸 수 있어요.");
                return;
            }

            PlusZoneDAO.AddResult result = plusDao.add(loginMember, name, address, lat, lon);
            switch (result) {
                case SUCCESS:
                    statusLabel.setText("장소 추가 요청이 접수되었습니다! (관리자 허가 후 지도에 표시됩니다)");
                    break;
                case BANNED:
                    refreshLoginMember();
                    statusLabel.setText("경고가 " + Member.MAX_WARNINGS + "번 쌓여서 더 이상 추가할 수 없어요.");
                    break;
                default:
                    statusLabel.setText("추가 중 오류가 났어요. 잠시 후 다시 시도해 주세요.");
            }
        } finally {
            mapPanel.setTempPin(null);
        }
    }

    private class RoundedButton extends JButton {
        public RoundedButton(String text) {
            super(text);
            setFont(new Font("맑은 고딕", Font.BOLD, 13));
            setForeground(new Color(47, 53, 66));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(new Cursor(Cursor.HAND_CURSOR));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (getModel().isRollover()) g2.setColor(new Color(240, 242, 245));
            else g2.setColor(new Color(255, 255, 255, 245));
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 15, 15);
            g2.setColor(new Color(200, 200, 200));
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 15, 15);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new MainFrame().setVisible(true));
    }
}