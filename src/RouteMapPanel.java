import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JPanel;

/**
 * 동선 지도. 장소의 위도/경도를 화면 좌표로 바꿔서 점으로 찍고,
 * 일정이 있으면 방문 순서대로 선을 이어 그린다. (일차마다 다른 색)
 */
public class RouteMapPanel extends JPanel {
    /** 일차별 색 (통계 차트에서도 같이 쓴다) */
    public static final Color[] DAY_COLORS = {
            new Color(220, 70, 60), new Color(40, 120, 220), new Color(40, 160, 90),
            new Color(230, 150, 30), new Color(140, 80, 200), new Color(0, 160, 170)
    };
    private static final int MARGIN = 45;

    private Trip trip;

    // 좌표 변환에 쓰는 값 (paintComponent 에서 계산)
    private double minX, maxY, scale;
    private int offsetX, offsetY;
    private double cosLat;

    public RouteMapPanel() {
        setBackground(Color.WHITE);
    }

    public void setTrip(Trip trip) {
        this.trip = trip;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        if (trip == null || (trip.getPlaces().isEmpty() && trip.getLodging() == null)) {
            g2.setColor(Color.GRAY);
            g2.drawString("장소를 추가하면 여기에 동선 지도가 그려집니다.", 20, 30);
            return;
        }

        List<Place> all = new ArrayList<>(trip.getPlaces());
        if (trip.getLodging() != null) all.add(trip.getLodging());
        prepareProjection(all);

        Itinerary it = trip.getItinerary();
        Place lodging = trip.getLodging();

        if (it == null) {
            // 일정이 없으면 장소만 회색 점으로
            for (Place p : trip.getPlaces()) {
                drawMarker(g2, p, Color.GRAY, "");
            }
            g2.setColor(Color.GRAY);
            g2.drawString("'일정 만들기'를 누르면 방문 순서가 선으로 표시됩니다.", 10, 18);
        } else {
            // 1) 선 먼저 그리기
            for (DayPlan day : it.getDays()) {
                g2.setColor(colorOf(day.getDayNumber()));
                g2.setStroke(new BasicStroke(2.5f));
                Place prev = lodging;
                for (Visit v : day.getVisits()) {
                    if (prev != null) drawLine(g2, prev, v.getPlace());
                    prev = v.getPlace();
                }
                if (lodging != null && prev != null && !day.getVisits().isEmpty()) {
                    drawLine(g2, prev, lodging);
                }
            }
            // 2) 그 위에 점과 이름
            for (DayPlan day : it.getDays()) {
                int order = 1;
                for (Visit v : day.getVisits()) {
                    drawMarker(g2, v.getPlace(), colorOf(day.getDayNumber()), String.valueOf(order++));
                }
            }
            for (Place p : it.getUnscheduled()) {
                drawMarker(g2, p, Color.GRAY, "×");
            }
            drawLegend(g2, it);
        }

        if (lodging != null) {
            int x = toX(lodging), y = toY(lodging);
            g2.setColor(Color.BLACK);
            g2.fillRect(x - 8, y - 8, 16, 16);
            g2.setColor(Color.WHITE);
            g2.setFont(getFont().deriveFont(Font.BOLD, 10f));
            g2.drawString("숙", x - 5, y + 4);
            g2.setColor(Color.BLACK);
            g2.setFont(getFont().deriveFont(Font.BOLD, 12f));
            g2.drawString(lodging.getName(), x + 12, y + 4);
        }
    }

    /** 일차 번호에 해당하는 색 */
    public static Color colorOf(int dayNumber) {
        return DAY_COLORS[(dayNumber - 1) % DAY_COLORS.length];
    }

    /** 모든 점이 화면 안에 들어오도록 축척과 위치를 계산한다. */
    private void prepareProjection(List<Place> points) {
        double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE;
        double minLng = Double.MAX_VALUE, maxLng = -Double.MAX_VALUE;
        for (Place p : points) {
            minLat = Math.min(minLat, p.getLat());
            maxLat = Math.max(maxLat, p.getLat());
            minLng = Math.min(minLng, p.getLng());
            maxLng = Math.max(maxLng, p.getLng());
        }
        // 경도 1도의 실제 길이는 위도에 따라 줄어들므로 cos(위도)를 곱해 준다
        cosLat = Math.cos(Math.toRadians((minLat + maxLat) / 2));
        minX = minLng * cosLat;
        maxY = maxLat;
        double rangeX = Math.max((maxLng - minLng) * cosLat, 0.0001);
        double rangeY = Math.max(maxLat - minLat, 0.0001);

        int w = getWidth() - 2 * MARGIN - 60;   // 오른쪽에 이름 쓸 자리 조금 남김
        int h = getHeight() - 2 * MARGIN;
        scale = Math.min(w / rangeX, h / rangeY);
        offsetX = MARGIN + (int) ((w - rangeX * scale) / 2);
        offsetY = MARGIN + (int) ((h - rangeY * scale) / 2);
    }

    private int toX(Place p) {
        return offsetX + (int) ((p.getLng() * cosLat - minX) * scale);
    }

    private int toY(Place p) {
        return offsetY + (int) ((maxY - p.getLat()) * scale);   // 화면은 아래로 갈수록 y 가 커진다
    }

    private void drawLine(Graphics2D g2, Place a, Place b) {
        g2.drawLine(toX(a), toY(a), toX(b), toY(b));
    }

    private void drawMarker(Graphics2D g2, Place p, Color color, String label) {
        int x = toX(p), y = toY(p);
        g2.setColor(color);
        g2.fillOval(x - 10, y - 10, 20, 20);
        g2.setColor(Color.WHITE);
        g2.setFont(getFont().deriveFont(Font.BOLD, 11f));
        int labelWidth = g2.getFontMetrics().stringWidth(label);
        g2.drawString(label, x - labelWidth / 2, y + 4);
        // 이름: 선과 겹쳐도 읽을 수 있게 반투명 흰 바탕을 먼저 깐다
        g2.setFont(getFont().deriveFont(12f));
        int nameWidth = g2.getFontMetrics().stringWidth(p.getName());
        g2.setColor(new Color(255, 255, 255, 200));
        g2.fillRect(x + 12, y - 8, nameWidth + 3, 16);
        g2.setColor(Color.DARK_GRAY);
        g2.drawString(p.getName(), x + 13, y + 4);
    }

    private void drawLegend(Graphics2D g2, Itinerary it) {
        int x = 10;
        g2.setFont(getFont().deriveFont(12f));
        for (DayPlan day : it.getDays()) {
            g2.setColor(colorOf(day.getDayNumber()));
            g2.fillRect(x, 8, 12, 12);
            g2.setColor(Color.DARK_GRAY);
            String text = day.getDayNumber() + "일차";
            g2.drawString(text, x + 16, 19);
            x += 28 + g2.getFontMetrics().stringWidth(text);
        }
    }
}
