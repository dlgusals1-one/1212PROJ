import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class MapPanel extends JPanel {
    private static final int TILE = 256;
    private static final int MIN_ZOOM = 6;
    private static final int MAX_ZOOM = 18;
    private static final int NEAR_COUNT = 3;
    private static final int R_NORMAL = 7;
    private static final int R_SELECTED = 11;

    private static final Color COLOR_PUBLIC = new Color(235, 77, 75);
    private static final Color COLOR_USER = new Color(240, 147, 43);

    private static final double[] SEOUL = {37.43, 37.70, 126.76, 127.19};

    private CigaPlace me;
    private double myLat, myLon;
    private boolean hasMe = false;
    private List<CigaPlace> zones = new ArrayList<>();
    private int hovered = -1;

    private Member loginMember = null;

    private boolean picking = false;
    private Consumer<double[]> pickCallback = null;
    private double[] tempPin = null;

    private BubblePanel infoBubble;
    private Consumer<CigaPlace> reportListener = null;
    private Timer hideTimer;

    private int zoom = 10;
    private double cx, cy;
    private double[] fitBounds = SEOUL;
    private double[] nearBounds = null;
    private boolean needFit = true;

    private int dragX, dragY;

    private JButton btnZoomIn = new CircleButton("+");
    private JButton btnZoomOut = new CircleButton("-");
    private JButton btnSeoul = new JButton("서울");
    private JButton btnNear = new JButton("근처");
    private RoundedButton btnRefresh = new RoundedButton("새로고침");

    private final Map<String, BufferedImage> cache = new ConcurrentHashMap<>();
    private final Set<String> loading = ConcurrentHashMap.newKeySet();
    private final Set<String> failed = ConcurrentHashMap.newKeySet();
    private final ExecutorService pool = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r);
        t.setDaemon(true);
        return t;
    });
    private final HttpClient http = HttpClient.newHttpClient();

    private Runnable refreshListener = null;

    public MapPanel() {
        setBackground(new Color(245, 247, 246));
        setLayout(null);

        infoBubble = new BubblePanel();
        infoBubble.setVisible(false);
        add(infoBubble);

        hideTimer = new Timer(300, e -> {
            if (!infoBubble.isMouseOver() && !isMouseOverMarker()) {
                infoBubble.setVisible(false);
                hovered = -1;
                repaint();
            }
        });
        hideTimer.setRepeats(false);

        setupCircleBtn(btnZoomIn, () -> zoomAt(1, getWidth() / 2, getHeight() / 2));
        setupCircleBtn(btnZoomOut, () -> zoomAt(-1, getWidth() / 2, getHeight() / 2));

        setupMapBtn(btnSeoul, () -> {
            fitBounds = SEOUL;
            needFit = true;
            repaint();
        });
        setupMapBtn(btnNear, () -> {
            if (nearBounds != null) {
                fitBounds = nearBounds;
                needFit = true;
                repaint();
            }
        });

        btnRefresh.addActionListener(e -> {
            if (refreshListener != null) refreshListener.run();
        });
        add(btnRefresh);

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                dragX = e.getX();
                dragY = e.getY();
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                cx -= e.getX() - dragX;
                cy -= e.getY() - dragY;
                dragX = e.getX();
                dragY = e.getY();
                updateBubblePosition();
                repaint();
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                zoomAt(e.getWheelRotation() < 0 ? 1 : -1, e.getX(), e.getY());
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                if (picking) return;
                int hit = findMarkerAt(e.getX(), e.getY());

                if (hit >= 0) {
                    if (hideTimer.isRunning()) hideTimer.stop();
                    if (hit != hovered) {
                        hovered = hit;
                        infoBubble.updateData(zones.get(hovered));
                        infoBubble.setSize(infoBubble.getPreferredSize());
                        infoBubble.setVisible(true);
                        updateBubblePosition();
                        repaint();
                    }
                } else {
                    if (hovered >= 0 && !infoBubble.isMouseOver() && !hideTimer.isRunning()) {
                        hideTimer.restart();
                    }
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (picking) {
                    if (e.getClickCount() == 1) {
                        double[] pos = {latAt(e.getY()), lonAt(e.getX())};
                        Consumer<double[]> callback = pickCallback;
                        cancelPicking();
                        callback.accept(pos);
                    }
                    return;
                }
                if (e.getClickCount() == 2) {
                    zoomAt(1, e.getX(), e.getY());
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    public void setRefreshListener(Runnable listener) {
        this.refreshListener = listener;
    }

    public void focusOnZone(CigaPlace zone) {
        if (zone == null) return;
        int index = zones.indexOf(zone); // 목록에 없으면 -1
        if (index < 0) return;

        hovered = index;
        this.zoom = 16;
        this.cx = worldX(zone.getLongitude(), zoom);
        this.cy = worldY(zone.getLatitude(), zoom);
        infoBubble.updateData(zone);
        infoBubble.setSize(infoBubble.getPreferredSize());
        infoBubble.setVisible(true);
        updateBubblePosition();
        repaint();
    }

    private void setupCircleBtn(JButton b, Runnable action) {
        b.setFont(new Font("맑은 고딕", Font.BOLD, 18));
        b.setForeground(new Color(47, 53, 66));
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run());
        add(b);
    }

    private void setupMapBtn(JButton b, Runnable action) {
        b.setMargin(new Insets(0, 0, 0, 0));
        b.setFocusable(false);
        b.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        b.setForeground(new Color(47, 53, 66));
        b.setBackground(new Color(255, 255, 255, 240));
        b.setBorder(BorderFactory.createLineBorder(new Color(200, 200, 200)));
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run());
        add(b);
    }

    public void setLoginMember(Member m) {
        this.loginMember = m;
        if (hovered >= 0 && infoBubble.isVisible()) {
            infoBubble.updateData(zones.get(hovered));
        }
    }

    private boolean isMouseOverMarker() {
        Point p = getMousePosition();
        if (p == null) return false;
        return findMarkerAt(p.x, p.y) >= 0;
    }

    public void setReportListener(Consumer<CigaPlace> listener) {
        this.reportListener = listener;
    }

    public void hideBubble() {
        if (hideTimer.isRunning()) hideTimer.stop();
        infoBubble.setVisible(false);
        hovered = -1;
        repaint();
    }

    private void updateBubblePosition() {
        if (!infoBubble.isVisible() || hovered < 0 || hovered >= zones.size()) return;
        CigaPlace z = zones.get(hovered);
        double left = cx - getWidth() / 2.0;
        double top = cy - getHeight() / 2.0;
        int px = (int) Math.round(worldX(z.getLongitude(), zoom) - left);
        int py = (int) Math.round(worldY(z.getLatitude(), zoom) - top);
        int bw = infoBubble.getWidth();
        int bh = infoBubble.getHeight();
        infoBubble.setLocation(px - bw / 2, py - bh - R_SELECTED - 5);
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        updateBubblePosition();

        int rightX = width - 55;
        btnZoomIn.setBounds(rightX, 80, 40, 40);
        btnZoomOut.setBounds(rightX, 125, 40, 40);

        btnSeoul.setBounds(rightX, 175, 40, 30);
        btnNear.setBounds(rightX, 210, 40, 30);

        btnRefresh.setBounds(width - 115, height - 55, 100, 38);
    }

    public void setData(CigaPlace me, List<CigaPlace> zones) {
        this.me = me;
        this.myLat = me.getLatitude();
        this.myLon = me.getLongitude();
        this.zones = zones;
        this.hasMe = true;
        this.hovered = -1;
        if (hideTimer.isRunning()) hideTimer.stop();
        infoBubble.setVisible(false);

        double minLat = myLat, maxLat = myLat, minLon = myLon, maxLon = myLon;
        int n = Math.min(NEAR_COUNT, zones.size());
        for (int i = 0; i < n; i++) {
            CigaPlace z = zones.get(i);
            minLat = Math.min(minLat, z.getLatitude());
            maxLat = Math.max(maxLat, z.getLatitude());
            minLon = Math.min(minLon, z.getLongitude());
            maxLon = Math.max(maxLon, z.getLongitude());
        }
        nearBounds = new double[]{minLat, maxLat, minLon, maxLon};
        fitBounds = nearBounds;
        needFit = true;
        repaint();
    }

    public void updateZones(List<CigaPlace> zones) {
        this.zones = zones;
        this.hovered = -1;
        if (hideTimer.isRunning()) hideTimer.stop();
        infoBubble.setVisible(false);
        repaint();
    }

    public void startPicking(Consumer<double[]> callback) {
        picking = true;
        pickCallback = callback;
        setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        if (hideTimer.isRunning()) hideTimer.stop();
        infoBubble.setVisible(false);
        repaint();
    }

    public void cancelPicking() {
        picking = false;
        pickCallback = null;
        setCursor(Cursor.getDefaultCursor());
        repaint();
    }

    public boolean isPicking() { return picking; }
    public void setTempPin(double[] pin) { this.tempPin = pin; repaint(); }
    private double lonAt(int px) { return (cx - getWidth() / 2.0 + px) / (TILE * (double) (1 << zoom)) * 360.0 - 180.0; }
    private double latAt(int py) { return Math.toDegrees(Math.atan(Math.sinh(Math.PI - 2.0 * Math.PI * (cy - getHeight() / 2.0 + py) / (TILE * (double) (1 << zoom))))); }

    private int findMarkerAt(int px, int py) {
        double left = cx - getWidth() / 2.0;
        double top = cy - getHeight() / 2.0;
        int hit = R_SELECTED + 5;
        for (int i = zones.size() - 1; i >= 0; i--) {
            CigaPlace z = zones.get(i);
            double x = worldX(z.getLongitude(), zoom) - left;
            double y = worldY(z.getLatitude(), zoom) - top;
            if ((px - x)*(px - x) + (py - y)*(py - y) <= hit * hit) return i;
        }
        return -1;
    }

    private void zoomAt(int dz, int mx, int my) {
        int newZoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom + dz));
        if (newZoom == zoom) return;
        double f = Math.pow(2, newZoom - zoom);
        cx = (cx - getWidth() / 2.0 + mx) * f - mx + getWidth() / 2.0;
        cy = (cy - getHeight() / 2.0 + my) * f - my + getHeight() / 2.0;
        zoom = newZoom;
        updateBubblePosition();
        repaint();
    }

    private void fitToBounds() {
        double minLat = fitBounds[0], maxLat = fitBounds[1];
        double minLon = fitBounds[2], maxLon = fitBounds[3];
        zoom = MIN_ZOOM;
        for (int z = MAX_ZOOM; z >= MIN_ZOOM; z--) {
            double w = Math.abs(worldX(maxLon, z) - worldX(minLon, z));
            double h = Math.abs(worldY(minLat, z) - worldY(maxLat, z));
            if (w <= getWidth() - 160 && h <= getHeight() - 160) { zoom = z; break; }
        }
        cx = (worldX(minLon, zoom) + worldX(maxLon, zoom)) / 2;
        cy = (worldY(minLat, zoom) + worldY(maxLat, zoom)) / 2;
    }

    private static double worldX(double lon, int zoom) { return (lon + 180.0) / 360.0 * TILE * (1 << zoom); }
    private static double worldY(double lat, int zoom) { double rad = Math.toRadians(lat); return (1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / Math.PI) / 2.0 * TILE * (1 << zoom); }

    private BufferedImage getTile(int z, int x, int y) {
        String key = z + "/" + x + "/" + y;
        BufferedImage img = cache.get(key);
        if (img == null && !failed.contains(key) && loading.add(key)) {
            pool.submit(() -> {
                try {
                    HttpRequest req = HttpRequest.newBuilder(URI.create("https://tile.openstreetmap.org/" + key + ".png")).header("User-Agent", "SigaZone/1.0").build();
                    HttpResponse<byte[]> res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
                    if (res.statusCode() == 200) cache.put(key, ImageIO.read(new ByteArrayInputStream(res.body())));
                    else failed.add(key);
                } catch (Exception e) { failed.add(key); }
                finally { loading.remove(key); SwingUtilities.invokeLater(this::repaint); }
            });
        }
        return img;
    }

    private Color markerColor(CigaPlace z) { return (z instanceof PlusSmokingZone) ? COLOR_USER : COLOR_PUBLIC; }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (needFit && getWidth() > 0) { fitToBounds(); needFit = false; }
        double left = cx - getWidth() / 2.0, top = cy - getHeight() / 2.0;

        int maxTile = 1 << zoom, tx0 = (int) Math.floor(left / TILE), tx1 = (int) Math.floor((left + getWidth()) / TILE);
        int ty0 = (int) Math.floor(top / TILE), ty1 = (int) Math.floor((top + getHeight()) / TILE);

        for (int tx = tx0; tx <= tx1; tx++) {
            for (int ty = ty0; ty <= ty1; ty++) {
                if (tx < 0 || tx >= maxTile || ty < 0 || ty >= maxTile) continue;
                int px = (int) Math.round(tx * TILE - left), py = (int) Math.round(ty * TILE - top);
                BufferedImage img = getTile(zoom, tx, ty);
                if (img != null) g2.drawImage(img, px, py, null);
                else { g2.setColor(new Color(236, 240, 241)); g2.fillRect(px, py, TILE, TILE); }
            }
        }

        if (tempPin != null) {
            int px = (int) Math.round(worldX(tempPin[1], zoom) - left), py = (int) Math.round(worldY(tempPin[0], zoom) - top);
            g2.setColor(new Color(240, 147, 43, 90)); g2.fillOval(px - 16, py - 16, 32, 32);
            g2.setColor(COLOR_USER); g2.fillOval(px - 6, py - 6, 12, 12);
            g2.setColor(Color.WHITE); g2.drawOval(px - 6, py - 6, 12, 12);
        }

        if (hasMe) {
            for (int i = 0; i < zones.size(); i++) {
                CigaPlace z = zones.get(i);
                int x = (int) Math.round(worldX(z.getLongitude(), zoom) - left), y = (int) Math.round(worldY(z.getLatitude(), zoom) - top);
                int r = (i == hovered) ? R_SELECTED : R_NORMAL;

                if (i == hovered) {
                    g2.setColor(new Color(253, 203, 110));
                    g2.fillOval(x - r - 3, y - r - 3, (r + 3) * 2, (r + 3) * 2);
                }
                g2.setColor(markerColor(z)); g2.fillOval(x - r, y - r, r * 2, r * 2);
                g2.setColor(Color.WHITE); g2.drawOval(x - r, y - r, r * 2, r * 2);
            }

            int mx = (int) Math.round(worldX(myLon, zoom) - left), my = (int) Math.round(worldY(myLat, zoom) - top);
            g2.setColor(new Color(72, 126, 176, 80));
            g2.fillOval(mx - 18, my - 18, 36, 36);
            g2.setColor(new Color(72, 126, 176));
            g2.fillOval(mx - 8, my - 8, 16, 16);
            g2.setColor(Color.WHITE); g2.drawOval(mx - 8, my - 8, 16, 16);
        }
    }

    private class CircleButton extends JButton {
        public CircleButton(String text) {
            super(text);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setMargin(new Insets(0, 0, 0, 0));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (getModel().isRollover()) g2.setColor(new Color(240, 242, 245));
            else g2.setColor(new Color(255, 255, 255, 245));
            g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
            g2.setColor(new Color(200, 200, 200));
            g2.drawOval(0, 0, getWidth() - 1, getHeight() - 1);
            g2.dispose();
            super.paintComponent(g);
        }

        @Override
        public boolean contains(int x, int y) {
            int radius = getWidth() / 2;
            return Math.pow(x - radius, 2) + Math.pow(y - radius, 2) <= Math.pow(radius, 2);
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

    private class BubblePanel extends JPanel {
        private JLabel nameL = new JLabel();
        private JLabel typeL = new JLabel();
        private JLabel addrL = new JLabel();
        private JLabel distL = new JLabel();
        private JLabel reportCountL = new JLabel();
        private JButton reportBtn = new JButton();
        private boolean mouseOver = false;

        public BubblePanel() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createEmptyBorder(15, 18, 45, 18));

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    mouseOver = true;
                    if (hideTimer.isRunning()) hideTimer.stop();
                }
                @Override
                public void mouseExited(MouseEvent e) {
                    mouseOver = false;
                    Point p = e.getPoint();
                    if (!contains(p) && !isMouseOverMarker()) {
                        if (!hideTimer.isRunning()) hideTimer.restart();
                    }
                }
            });

            nameL.setFont(new Font("맑은 고딕", Font.BOLD, 16));
            nameL.setForeground(new Color(47, 53, 66));
            typeL.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
            typeL.setForeground(new Color(116, 125, 140));
            addrL.setFont(new Font("맑은 고딕", Font.PLAIN, 13));
            addrL.setForeground(new Color(87, 96, 111));
            distL.setFont(new Font("맑은 고딕", Font.PLAIN, 13));
            distL.setForeground(new Color(72, 126, 176));
            reportCountL.setFont(new Font("맑은 고딕", Font.BOLD, 12));
            reportCountL.setForeground(new Color(235, 77, 75));
            reportBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
            reportBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            reportBtn.addActionListener(e -> {
                if (reportListener != null && hovered >= 0) {
                    reportListener.accept(zones.get(hovered));
                }
            });

            add(nameL);
            add(Box.createVerticalStrut(2));
            add(typeL);
            add(Box.createVerticalStrut(8));
            add(addrL);
            add(Box.createVerticalStrut(4));
            add(distL);
            add(Box.createVerticalStrut(4));
            add(reportCountL);
            add(Box.createVerticalStrut(10));
            add(reportBtn);
        }

        public boolean isMouseOver() { return mouseOver; }

        public void updateData(CigaPlace z) {
            nameL.setText(z.getName());
            addrL.setText(z.getAddress() == null || z.getAddress().isBlank() ? "(주소 정보 없음)" : z.getAddress());

            if (hasMe) {
                distL.setText("내 위치에서 약 " + Math.round(z.distanceFrom(myLat, myLon)) + "m 떨어져 있습니다.");
                distL.setVisible(true);
            } else {
                distL.setVisible(false);
            }

            if (z instanceof PlusSmokingZone) {
                PlusSmokingZone pz = (PlusSmokingZone) z;
                typeL.setText(z.getTypeName() + " (등록자: " + pz.getOwnerName() + ")");
                int reportCount = new PlusZoneDAO().getReportCount(pz.getId());
                int limit = PlusZoneDAO.REPORT_LIMIT;
                reportCountL.setText("허위 신고 누적: " + reportCount + " / " + limit + "회 (2회 누적 시 자동 철거)");
                reportCountL.setVisible(true);

                boolean alreadyReported = false;
                if (loginMember != null) {
                    alreadyReported = new PlusZoneDAO().hasReported(pz.getId(), loginMember.getId());
                }

                if (alreadyReported) {
                    reportBtn.setText("신고 취소하기");
                    reportBtn.setForeground(new Color(164, 176, 190));
                } else {
                    reportBtn.setText("이 장소 오류/허위 신고하기");
                    reportBtn.setForeground(new Color(235, 77, 75));
                }
                reportBtn.setVisible(true);
            } else {
                typeL.setText("공공데이터 등록 구역");
                reportCountL.setVisible(false);
                reportBtn.setVisible(false);
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            int r = 16;
            int arrowH = 15;
            int arrowW = 20;
            int bubbleW = w - 10;
            int bubbleH = h - arrowH;

            g2.setColor(new Color(0, 0, 0, 20));
            g2.fillRoundRect(7, 7, bubbleW - 4, bubbleH - 4, r, r);
            g2.setColor(Color.WHITE);
            g2.fillRoundRect(5, 5, bubbleW - 10, bubbleH - 10, r, r);
            g2.setColor(new Color(206, 214, 224));
            g2.drawRoundRect(5, 5, bubbleW - 10, bubbleH - 10, r, r);

            int tailX = w / 2;
            int[] px = {tailX - arrowW / 2, tailX, tailX + arrowW / 2};
            int[] py = {bubbleH - 5, h - 5, bubbleH - 5};
            g2.setColor(Color.WHITE);
            g2.fillPolygon(px, py, 3);
            g2.setColor(new Color(206, 214, 224));
            g2.drawLine(px[0], py[0], px[1], py[1]);
            g2.drawLine(px[1], py[1], px[2], py[2]);
            g2.setColor(Color.WHITE);
            g2.drawLine(px[0] + 1, py[0], px[2] - 1, py[0]);
            g2.dispose();
            super.paintComponent(g);
        }
    }
}