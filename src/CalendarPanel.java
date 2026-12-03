import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

/**
 * 달력 뷰. 여행 기간에 해당하는 날짜를 색으로 표시한다.
 * - 주황색: 지금 선택한 여행의 날짜 (몇 일차인지도 표시)
 * - 하늘색: 다른 여행의 날짜
 * 날짜를 누르면 onDayClicked 로 알려 준다.
 */
public class CalendarPanel extends JPanel {
    private static final Color SELECTED_TRIP = new Color(255, 200, 120);
    private static final Color OTHER_TRIP = new Color(190, 220, 250);
    private static final String[] WEEKDAYS = {"일", "월", "화", "수", "목", "금", "토"};

    private YearMonth month = YearMonth.now();
    private Collection<Trip> trips = new ArrayList<>();
    private Trip selected;
    private Consumer<LocalDate> onDayClicked;

    private final JLabel monthLabel = new JLabel("", SwingConstants.CENTER);
    private final JPanel grid = new JPanel(new GridLayout(0, 7, 3, 3));

    public CalendarPanel() {
        setLayout(new BorderLayout(5, 5));
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JButton prev = new JButton("◀");
        JButton next = new JButton("▶");
        JButton today = new JButton("오늘");
        prev.addActionListener(e -> showMonth(month.minusMonths(1)));
        next.addActionListener(e -> showMonth(month.plusMonths(1)));
        today.addActionListener(e -> showMonth(YearMonth.now()));

        monthLabel.setFont(monthLabel.getFont().deriveFont(Font.BOLD, 18f));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.CENTER, 15, 0));
        top.add(prev);
        top.add(monthLabel);
        top.add(next);
        top.add(today);

        add(top, BorderLayout.NORTH);
        add(grid, BorderLayout.CENTER);
        add(new JLabel("주황: 선택한 여행 / 하늘: 다른 여행 / 날짜를 누르면 그날 일정을 보여 줍니다",
                SwingConstants.CENTER), BorderLayout.SOUTH);
        rebuild();
    }

    public void setOnDayClicked(Consumer<LocalDate> action) {
        this.onDayClicked = action;
    }

    /** 표시할 여행 목록과 선택된 여행을 바꾼다. 선택된 여행이 있으면 그 여행의 출발 달로 이동한다. */
    public void setData(Collection<Trip> trips, Trip selected) {
        this.trips = trips;
        this.selected = selected;
        if (selected != null) {
            month = YearMonth.from(selected.getStartDate());
        }
        rebuild();
    }

    private void showMonth(YearMonth newMonth) {
        month = newMonth;
        rebuild();
    }

    /** 현재 달의 날짜 칸들을 새로 만든다. */
    private void rebuild() {
        monthLabel.setText(month.getYear() + "년 " + month.getMonthValue() + "월");
        grid.removeAll();

        for (int i = 0; i < 7; i++) {
            JLabel head = new JLabel(WEEKDAYS[i], SwingConstants.CENTER);
            head.setFont(head.getFont().deriveFont(Font.BOLD));
            if (i == 0) head.setForeground(Color.RED);
            if (i == 6) head.setForeground(Color.BLUE);
            grid.add(head);
        }

        // 1일이 시작하는 요일만큼 빈 칸 (일요일=0 ... 토요일=6)
        int offset = month.atDay(1).getDayOfWeek().getValue() % 7;
        for (int i = 0; i < offset; i++) {
            grid.add(new JLabel());
        }

        for (int d = 1; d <= month.lengthOfMonth(); d++) {
            grid.add(makeDayButton(month.atDay(d)));
        }
        grid.revalidate();
        grid.repaint();
    }

    private JButton makeDayButton(LocalDate date) {
        String text = String.valueOf(date.getDayOfMonth());
        Color background = Color.WHITE;
        StringBuilder tip = new StringBuilder();

        for (Trip t : trips) {
            boolean inTrip = !date.isBefore(t.getStartDate()) && !date.isAfter(t.getEndDate());
            if (!inTrip) continue;
            tip.append(tip.length() == 0 ? "" : ", ").append(t.getTitle());
            if (t == selected) {
                long dayNumber = ChronoUnit.DAYS.between(t.getStartDate(), date) + 1;
                text = "<html><center>" + date.getDayOfMonth() + "<br><small>" + dayNumber + "일차</small></center></html>";
                background = SELECTED_TRIP;
            } else if (background == Color.WHITE) {
                background = OTHER_TRIP;
            }
        }

        JButton button = new JButton(text);
        button.setContentAreaFilled(false);  // 룩앤필과 상관없이 배경색이 보이도록
        button.setOpaque(true);
        button.setBackground(background);
        button.setFocusPainted(false);
        boolean isToday = date.equals(LocalDate.now());
        button.setBorder(BorderFactory.createLineBorder(isToday ? Color.RED : Color.LIGHT_GRAY, isToday ? 2 : 1));
        if (tip.length() > 0) button.setToolTipText(tip.toString());
        button.addActionListener(e -> {
            if (onDayClicked != null) onDayClicked.accept(date);
        });
        return button;
    }
}
