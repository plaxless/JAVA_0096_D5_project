import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Map;
import java.util.TreeMap;
import javax.swing.JPanel;

/**
 * 통계 차트 (직접 그리는 막대그래프 2개).
 * - 왼쪽: 카테고리별 체류 시간 합계
 * - 오른쪽: 일차별 시간 (체류 시간 + 이동 시간을 쌓아서 표시)
 */
public class StatsChartPanel extends JPanel {
    private static final Color BAR_COLOR = new Color(90, 150, 220);
    private static final Color TRAVEL_COLOR = new Color(170, 170, 170);

    private Trip trip;

    public StatsChartPanel() {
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

        if (trip == null || trip.getPlaces().isEmpty()) {
            g2.setColor(Color.GRAY);
            g2.drawString("장소를 추가하면 통계가 표시됩니다.", 20, 30);
            return;
        }

        // ----- 맨 위 요약 한 줄 -----
        int totalStay = 0;
        int visitedCount = 0;
        Map<String, Integer> stayByCategory = new TreeMap<>();  // 카테고리 → 체류 시간 합계
        for (Place p : trip.getPlaces()) {
            totalStay += p.getStayMinutes();
            if (p.isVisited()) visitedCount++;
            stayByCategory.merge(p.getCategory(), p.getStayMinutes(), Integer::sum);
        }
        String summary = "장소 " + trip.getPlaces().size() + "곳 · 방문 완료 " + visitedCount
                + "곳 · 총 체류 " + toHourMin(totalStay);
        Itinerary it = trip.getItinerary();
        if (it != null) {
            int totalTravel = 0;
            for (DayPlan d : it.getDays()) totalTravel += d.getTotalTravelMinutes();
            summary += " · 총 이동 " + toHourMin(totalTravel);
        }
        g2.setColor(Color.DARK_GRAY);
        g2.setFont(getFont().deriveFont(Font.BOLD, 14f));
        g2.drawString(summary, 20, 28);

        int half = getWidth() / 2;
        int top = 50;
        int height = getHeight() - top - 10;

        // ----- 왼쪽: 카테고리별 체류 시간 -----
        String[] labels = stayByCategory.keySet().toArray(new String[0]);
        int[][] values = new int[labels.length][1];
        for (int i = 0; i < labels.length; i++) {
            values[i][0] = stayByCategory.get(labels[i]);
        }
        drawBarChart(g2, "카테고리별 체류 시간(분)", labels, values, new Color[]{BAR_COLOR},
                10, top, half - 20, height);

        // ----- 오른쪽: 일차별 체류 + 이동 시간 -----
        if (it == null) {
            g2.setColor(Color.GRAY);
            g2.setFont(getFont().deriveFont(13f));
            g2.drawString("일정을 만들면 일차별 시간 그래프가 표시됩니다.", half + 20, top + 30);
        } else {
            int n = it.getDays().size();
            String[] dayLabels = new String[n];
            int[][] dayValues = new int[n][2];
            for (int i = 0; i < n; i++) {
                DayPlan d = it.getDays().get(i);
                dayLabels[i] = d.getDayNumber() + "일차";
                for (Visit v : d.getVisits()) {
                    dayValues[i][0] += v.getPlace().getStayMinutes();
                }
                dayValues[i][1] = d.getTotalTravelMinutes();
            }
            drawBarChart(g2, "일차별 시간(분): 파랑=체류, 회색=이동", dayLabels, dayValues,
                    new Color[]{BAR_COLOR, TRAVEL_COLOR}, half + 10, top, half - 20, height);
        }
    }

    /**
     * 막대그래프 하나를 그린다.
     * values[i] 에 값이 여러 개면 한 막대 안에 아래부터 차례로 쌓는다.
     */
    private void drawBarChart(Graphics2D g2, String title, String[] labels, int[][] values,
                              Color[] colors, int x, int y, int w, int h) {
        g2.setColor(Color.DARK_GRAY);
        g2.setFont(getFont().deriveFont(Font.BOLD, 13f));
        g2.drawString(title, x + 10, y + 15);
        if (labels.length == 0) return;

        // 가장 큰 막대의 합계 (높이 비율을 정하는 기준)
        int max = 1;
        for (int[] stack : values) {
            int sum = 0;
            for (int v : stack) sum += v;
            max = Math.max(max, sum);
        }

        int chartTop = y + 45;
        int chartBottom = y + h - 30;
        int chartHeight = chartBottom - chartTop;
        int slot = (w - 20) / labels.length;          // 막대 하나가 차지하는 가로 칸
        int barWidth = Math.min(60, slot * 2 / 3);

        g2.setColor(Color.LIGHT_GRAY);
        g2.drawLine(x + 10, chartBottom, x + w - 10, chartBottom);   // 바닥 선

        g2.setFont(getFont().deriveFont(12f));
        FontMetrics fm = g2.getFontMetrics();
        for (int i = 0; i < labels.length; i++) {
            int barX = x + 10 + i * slot + (slot - barWidth) / 2;
            int barY = chartBottom;
            int sum = 0;
            for (int k = 0; k < values[i].length; k++) {
                int barHeight = (int) ((long) values[i][k] * chartHeight / max);
                barY -= barHeight;
                g2.setColor(colors[k]);
                g2.fillRect(barX, barY, barWidth, barHeight);
                sum += values[i][k];
            }
            g2.setColor(Color.DARK_GRAY);
            String number = String.valueOf(sum);
            g2.drawString(number, barX + (barWidth - fm.stringWidth(number)) / 2, barY - 4);
            g2.drawString(labels[i], barX + (barWidth - fm.stringWidth(labels[i])) / 2, chartBottom + 16);
        }
    }

    private static String toHourMin(int minutes) {
        return (minutes / 60) + "시간 " + (minutes % 60) + "분";
    }
}
