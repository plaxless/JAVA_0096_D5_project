import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

/**
 * 여행 일정 플래너 - Swing GUI 버전 (프로그램 시작점).
 *
 * 콘솔 버전에서 만든 클래스(Trip, Place, TripManager, RouteOptimizer, FileStorage, OfflineMapsService ...)를
 * 그대로 쓰고, 화면만 Swing 으로 바꿨다.
 *
 * 화면 구성
 *  - 왼쪽: 여행 목록(JList) + 검색창 + 새 여행/수정/삭제 버튼
 *  - 오른쪽 탭: [장소] JTable + 완료 체크박스 + 진행률 바 / [일정] 일정표 + 동선 지도
 *               [달력] 달력 뷰 / [통계] 막대 차트
 */
public class TravelPlannerGui extends JFrame {
    private static final String DATA_FILE = "data/trips.txt";
    private static final String ALL_CATEGORIES = "전체";
    private static final String[] DEFAULT_CATEGORIES = {"관광", "맛집", "카페", "쇼핑", "기타"};

    // ----- 콘솔 버전과 같은 로직 객체들 -----
    private final TripManager manager = new TripManager();
    private final FileStorage storage = new FileStorage(DATA_FILE);
    private final MapsService maps;
    private final RouteOptimizer optimizer;

    private Trip current;   // 지금 선택된 여행 (없으면 null)

    // ----- 왼쪽: 여행 목록 -----
    private final DefaultListModel<Trip> tripListModel = new DefaultListModel<>();
    private final JList<Trip> tripList = new JList<>(tripListModel);
    private final JTextField searchField = new JTextField();

    // ----- 오른쪽: 여행 상세 -----
    private final JLabel headerLabel = new JLabel(" ");
    private final JTabbedPane tabs = new JTabbedPane();

    // [장소] 탭
    private final JTextField placeField = new JTextField(18);
    private final PlaceTableModel placeModel = new PlaceTableModel();
    private final JTable placeTable = new JTable(placeModel);
    private final TableRowSorter<PlaceTableModel> placeSorter = new TableRowSorter<>(placeModel);
    private final JComboBox<String> categoryFilter = new JComboBox<>();
    private final JProgressBar progressBar = new JProgressBar(0, 100);

    // [일정] 탭
    private final DefaultTableModel itineraryModel = new DefaultTableModel(
            new String[]{"일차", "날짜", "도착", "출발", "장소", "카테고리", "이동(분)"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;   // 일정표는 보기 전용
        }
    };
    private final JLabel itineraryInfo = new JLabel(" ");
    private final RouteMapPanel mapPanel = new RouteMapPanel();

    // [달력], [통계] 탭
    private final CalendarPanel calendarPanel = new CalendarPanel();
    private final StatsChartPanel statsPanel = new StatsChartPanel();

    private final JLabel statusLabel = new JLabel(" ");
    private final List<JButton> tripButtons = new ArrayList<>();  // 여행을 선택해야 쓸 수 있는 버튼들
    private boolean updatingFilter;   // 콤보박스를 코드로 바꾸는 중인지 (이벤트 무시용)

    public TravelPlannerGui(MapsService maps) {
        super("여행 일정 플래너");
        this.maps = maps;
        this.optimizer = new RouteOptimizer(maps);

        try {
            storage.load(manager);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "데이터 불러오기 실패: " + e.getMessage(),
                    "오류", JOptionPane.ERROR_MESSAGE);
        }

        buildUi();
        refreshTripList();
        setStatus(null);

        // 창을 닫을 때 자동 저장
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                saveAndExit();
            }
        });
        setSize(1150, 720);
        setLocationRelativeTo(null);
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            // 실패하면 기본 룩앤필 사용
        }
        MapsService maps = new OfflineMapsService();   // 오프라인 지도 사용

        // Swing 화면은 반드시 이벤트 스레드에서 만든다
        SwingUtilities.invokeLater(() -> {
            TravelPlannerGui frame = new TravelPlannerGui(maps);
            frame.setVisible(true);
            frame.showUpcomingAlert();
        });
    }

    // =====================================================================
    //  화면 만들기
    // =====================================================================

    private void buildUi() {
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildTripListPanel(), buildDetailPanel());
        split.setDividerLocation(280);

        statusLabel.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        setLayout(new BorderLayout());
        add(split, BorderLayout.CENTER);
        add(statusLabel, BorderLayout.SOUTH);
    }

    /** 왼쪽: 검색창 + 여행 목록 + 버튼 */
    private JPanel buildTripListPanel() {
        JPanel panel = new JPanel(new BorderLayout(5, 5));
        panel.setBorder(BorderFactory.createTitledBorder("내 여행"));

        JPanel searchPanel = new JPanel(new BorderLayout(5, 0));
        searchPanel.add(new JLabel("검색"), BorderLayout.WEST);
        searchPanel.add(searchField, BorderLayout.CENTER);
        searchField.setToolTipText("여행 이름, 지역, 장소 이름으로 검색");
        // 키 입력 이벤트: 글자를 칠 때마다 목록을 다시 거른다
        searchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyReleased(KeyEvent e) {
                refreshTripList();
            }
        });

        tripList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tripList.setCellRenderer(new TripCellRenderer());
        tripList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                current = tripList.getSelectedValue();
                refreshTripView();
            }
        });

        JButton addButton = new JButton("새 여행");
        JButton editButton = new JButton("수정");
        JButton deleteButton = new JButton("삭제");
        addButton.addActionListener(e -> createTrip());
        editButton.addActionListener(e -> editTrip());
        deleteButton.addActionListener(e -> deleteTrip());
        tripButtons.add(editButton);
        tripButtons.add(deleteButton);

        JPanel buttons = new JPanel(new GridLayout(1, 3, 5, 0));
        buttons.add(addButton);
        buttons.add(editButton);
        buttons.add(deleteButton);

        panel.add(searchPanel, BorderLayout.NORTH);
        panel.add(new JScrollPane(tripList), BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** 오른쪽: 여행 제목 + 탭 4개 */
    private JPanel buildDetailPanel() {
        headerLabel.setFont(headerLabel.getFont().deriveFont(Font.BOLD, 15f));
        headerLabel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        tabs.addTab("장소", buildPlacesTab());
        tabs.addTab("일정", buildItineraryTab());
        tabs.addTab("달력", calendarPanel);
        tabs.addTab("통계", statsPanel);
        calendarPanel.setOnDayClicked(this::showDayDetail);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(headerLabel, BorderLayout.NORTH);
        panel.add(tabs, BorderLayout.CENTER);
        return panel;
    }

    /** [장소] 탭: 장소 추가 입력창, 장소 표, 진행률 바 */
    private JPanel buildPlacesTab() {
        JButton addButton = new JButton("검색해서 추가");
        JButton lodgingButton = new JButton("숙소 설정");
        JButton editButton = new JButton("수정");
        JButton deleteButton = new JButton("삭제");
        addButton.addActionListener(e -> addPlace());
        placeField.addActionListener(e -> addPlace());      // 입력창에서 Enter 를 눌러도 추가
        lodgingButton.addActionListener(e -> setLodging());
        editButton.addActionListener(e -> editPlace());
        deleteButton.addActionListener(e -> deletePlace());
        tripButtons.add(addButton);
        tripButtons.add(lodgingButton);
        tripButtons.add(editButton);
        tripButtons.add(deleteButton);

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(new JLabel("가고 싶은 장소"));
        top.add(placeField);
        top.add(addButton);
        top.add(lodgingButton);

        // 표 설정
        placeTable.setRowSorter(placeSorter);            // 열 제목을 누르면 정렬
        placeTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        placeTable.setRowHeight(24);
        placeTable.getColumnModel().getColumn(0).setMaxWidth(50);
        placeTable.getColumnModel().getColumn(3).setMaxWidth(70);
        placeTable.getColumnModel().getColumn(4).setPreferredWidth(220);
        placeModel.setOnVisitedChanged(this::refreshProgress);   // 체크박스 → 진행률 갱신
        placeTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                // 더블클릭하면 수정 (체크박스 열은 제외)
                if (e.getClickCount() == 2 && placeTable.columnAtPoint(e.getPoint()) != 0) {
                    editPlace();
                }
            }
        });
        placeTable.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DELETE) {   // Delete 키로 삭제
                    deletePlace();
                }
            }
        });

        categoryFilter.addActionListener(e -> {
            if (!updatingFilter) applyCategoryFilter();
        });
        progressBar.setStringPainted(true);
        progressBar.setPreferredSize(new Dimension(220, 22));

        JPanel bottomLeft = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bottomLeft.add(editButton);
        bottomLeft.add(deleteButton);
        bottomLeft.add(new JLabel("   카테고리"));
        bottomLeft.add(categoryFilter);
        JPanel bottomRight = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        bottomRight.add(new JLabel("방문 진행률"));
        bottomRight.add(progressBar);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(bottomLeft, BorderLayout.WEST);
        bottom.add(bottomRight, BorderLayout.EAST);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(placeTable), BorderLayout.CENTER);
        panel.add(bottom, BorderLayout.SOUTH);
        return panel;
    }

    /** [일정] 탭: 일정 만들기 버튼, 일정표, 동선 지도 */
    private JPanel buildItineraryTab() {
        JButton buildButton = new JButton("동선 최적화 → 일정 만들기");
        buildButton.addActionListener(e -> buildItinerary());
        tripButtons.add(buildButton);

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(buildButton);
        top.add(itineraryInfo);

        JTable table = new JTable(itineraryModel);
        table.setRowHeight(22);
        table.getColumnModel().getColumn(0).setMaxWidth(50);
        table.getColumnModel().getColumn(4).setPreferredWidth(200);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), mapPanel);
        split.setDividerLocation(230);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(top, BorderLayout.NORTH);
        panel.add(split, BorderLayout.CENTER);
        return panel;
    }

    // =====================================================================
    //  화면 새로 고침
    // =====================================================================

    /** 여행 목록을 검색어에 맞게 다시 채운다. */
    private void refreshTripList() {
        String keyword = searchField.getText().trim();
        Collection<Trip> trips = keyword.isEmpty() ? manager.getAllTrips() : manager.searchByKeyword(keyword);

        Trip keep = current;
        tripListModel.clear();
        for (Trip t : trips) {
            tripListModel.addElement(t);
        }
        if (keep != null && tripListModel.contains(keep)) {
            tripList.setSelectedValue(keep, true);
        } else {
            current = null;
            refreshTripView();
        }
    }

    /** 선택된 여행의 내용을 오른쪽 화면 전체에 반영한다. */
    private void refreshTripView() {
        for (JButton b : tripButtons) {
            b.setEnabled(current != null);
        }
        if (current == null) {
            headerLabel.setText("왼쪽에서 여행을 선택하거나 '새 여행'을 눌러 주세요.");
            placeModel.setPlaces(new ArrayList<>());
        } else {
            String lodging = current.getLodging() == null ? "없음" : current.getLodging().getName();
            headerLabel.setText(current.getTitle() + "  (" + current.getDestination() + ")   "
                    + current.getStartDate() + " ~ " + current.getEndDate()
                    + "   " + dDayText(current) + "   숙소: " + lodging);
            placeModel.setPlaces(current.getPlaces());
        }
        refreshCategoryFilter();
        refreshProgress();
        refreshItineraryTable();
        mapPanel.setTrip(current);
        calendarPanel.setData(manager.getAllTrips(), current);
        tripList.repaint();   // 목록에 보이는 장소 수 등이 바뀌었을 수 있다
    }

    /** 카테고리 콤보박스를 현재 여행의 카테고리로 다시 채운다. */
    private void refreshCategoryFilter() {
        updatingFilter = true;
        Object selected = categoryFilter.getSelectedItem();
        categoryFilter.removeAllItems();
        categoryFilter.addItem(ALL_CATEGORIES);
        if (current != null) {
            // Set 으로 중복을 없애고 가나다순으로 정렬
            Set<String> categories = new TreeSet<>();
            for (Place p : current.getPlaces()) {
                categories.add(p.getCategory());
            }
            for (String category : categories) {
                categoryFilter.addItem(category);
            }
        }
        categoryFilter.setSelectedItem(selected == null ? ALL_CATEGORIES : selected);
        if (categoryFilter.getSelectedItem() == null) {
            categoryFilter.setSelectedItem(ALL_CATEGORIES);
        }
        updatingFilter = false;
        applyCategoryFilter();
    }

    /** 선택한 카테고리의 장소만 표에 보이게 한다. (조건 검색) */
    private void applyCategoryFilter() {
        String selected = (String) categoryFilter.getSelectedItem();
        if (selected == null || selected.equals(ALL_CATEGORIES)) {
            placeSorter.setRowFilter(null);
        } else {
            placeSorter.setRowFilter(RowFilter.regexFilter("^" + Pattern.quote(selected) + "$", 2));
        }
    }

    /** 방문 완료한 장소 비율을 진행률 바에 표시한다. */
    private void refreshProgress() {
        int total = (current == null) ? 0 : current.getPlaces().size();
        int done = 0;
        if (current != null) {
            for (Place p : current.getPlaces()) {
                if (p.isVisited()) done++;
            }
        }
        progressBar.setValue(total == 0 ? 0 : done * 100 / total);
        progressBar.setString(done + " / " + total + "곳 방문");
        statsPanel.setTrip(current);
    }

    /** 일정표(JTable)를 현재 여행의 일정으로 다시 채운다. */
    private void refreshItineraryTable() {
        itineraryModel.setRowCount(0);
        Itinerary it = (current == null) ? null : current.getItinerary();
        if (it == null) {
            itineraryInfo.setText(current == null ? " " : "아직 일정이 없습니다. 장소를 추가한 뒤 버튼을 눌러 주세요.");
            return;
        }
        itineraryInfo.setText("이동 시간 출처: " + it.getSourceName());
        Place lodging = current.getLodging();
        for (DayPlan day : it.getDays()) {
            String dayText = day.getDayNumber() + "일차";
            if (day.getVisits().isEmpty()) {
                itineraryModel.addRow(new Object[]{dayText, day.getDate(), "", "", "(자유 시간)", "", ""});
                continue;
            }
            if (lodging != null) {
                itineraryModel.addRow(new Object[]{dayText, day.getDate(), "",
                        Visit.formatTime(current.getDayStartMin()), lodging.getName() + " 출발", "숙소", ""});
            }
            int last = 0;
            for (Visit v : day.getVisits()) {
                itineraryModel.addRow(new Object[]{dayText, day.getDate(),
                        Visit.formatTime(v.getArrivalMin()), Visit.formatTime(v.getDepartureMin()),
                        v.getPlace().getName(), v.getPlace().getCategory(), v.getTravelMinutes()});
                last = v.getDepartureMin();
            }
            if (lodging != null) {
                itineraryModel.addRow(new Object[]{dayText, day.getDate(),
                        Visit.formatTime(last + day.getReturnTravelMinutes()), "",
                        lodging.getName() + " 도착", "숙소", day.getReturnTravelMinutes()});
            }
        }
        for (Place p : it.getUnscheduled()) {
            itineraryModel.addRow(new Object[]{"제외", "", "", "", p.getName() + " (시간 부족)", p.getCategory(), ""});
        }
    }

    // =====================================================================
    //  여행 추가 / 수정 / 삭제
    // =====================================================================

    private void createTrip() {
        Trip t = showTripForm(null);
        if (t != null) {
            current = t;
            searchField.setText("");
            refreshTripList();
        }
    }

    private void editTrip() {
        if (current == null) return;
        if (showTripForm(current) != null) {
            refreshTripView();
        }
    }

    private void deleteTrip() {
        if (current == null) return;
        int answer = JOptionPane.showConfirmDialog(this,
                "'" + current.getTitle() + "' 여행을 삭제할까요?", "여행 삭제", JOptionPane.YES_NO_OPTION);
        if (answer == JOptionPane.YES_OPTION) {
            manager.deleteTrip(current.getId());
            current = null;
            refreshTripList();
        }
    }

    /**
     * 여행 정보 입력 창. trip 이 null 이면 새로 만들고, 아니면 그 여행을 수정한다.
     * 취소하면 null 을 돌려준다. 입력이 잘못되면 알려 주고 다시 입력받는다.
     */
    private Trip showTripForm(Trip trip) {
        JTextField title = new JTextField(trip == null ? "" : trip.getTitle());
        JTextField destination = new JTextField(trip == null ? "" : trip.getDestination());
        JTextField start = new JTextField(trip == null ? LocalDate.now().plusDays(7).toString()
                : trip.getStartDate().toString());
        JSpinner days = new JSpinner(new SpinnerNumberModel(trip == null ? 2 : trip.getDays(), 1, 30, 1));
        JTextField dayStart = new JTextField(trip == null ? "09:00" : Visit.formatTime(trip.getDayStartMin()));
        JTextField dayEnd = new JTextField(trip == null ? "21:00" : Visit.formatTime(trip.getDayEndMin()));

        JPanel form = new JPanel(new GridLayout(0, 2, 5, 5));
        form.add(new JLabel("여행 이름"));
        form.add(title);
        form.add(new JLabel("여행 지역"));
        form.add(destination);
        form.add(new JLabel("출발 날짜 (yyyy-mm-dd)"));
        form.add(start);
        form.add(new JLabel("여행 일수"));
        form.add(days);
        form.add(new JLabel("하루 시작 시각 (HH:mm)"));
        form.add(dayStart);
        form.add(new JLabel("하루 종료 시각 (HH:mm)"));
        form.add(dayEnd);

        while (true) {
            int answer = JOptionPane.showConfirmDialog(this, form,
                    trip == null ? "새 여행 만들기" : "여행 정보 수정",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) {
                return null;
            }
            try {
                if (title.getText().trim().isEmpty()) {
                    throw new IllegalArgumentException("여행 이름을 입력하세요.");
                }
                LocalDate startDate = LocalDate.parse(start.getText().trim());
                int startMin = parseTime(dayStart.getText());
                int endMin = parseTime(dayEnd.getText());
                if (endMin <= startMin) {
                    throw new IllegalArgumentException("종료 시각이 시작 시각보다 늦어야 합니다.");
                }
                int dayCount = (Integer) days.getValue();

                if (trip == null) {
                    return manager.createTrip(title.getText().trim(), destination.getText().trim(),
                            startDate, dayCount, startMin, endMin);
                }
                trip.setTitle(title.getText().trim());
                trip.setDestination(destination.getText().trim());
                // 값이 실제로 바뀐 경우에만 setter 호출 (setter 가 기존 일정을 지우기 때문)
                if (!startDate.equals(trip.getStartDate())) trip.setStartDate(startDate);
                if (dayCount != trip.getDays()) trip.setDays(dayCount);
                if (startMin != trip.getDayStartMin() || endMin != trip.getDayEndMin()) {
                    trip.setDayTime(startMin, endMin);
                }
                return trip;
            } catch (DateTimeParseException e) {
                showError("날짜는 2026-12-24, 시각은 09:30 처럼 입력하세요.");
            } catch (IllegalArgumentException e) {
                showError(e.getMessage());
            }
        }
    }

    /** "9:00" 또는 "09:00" → 자정부터 분 */
    private static int parseTime(String text) {
        String s = text.trim();
        LocalTime t = LocalTime.parse(s.length() == 4 ? "0" + s : s);
        return t.getHour() * 60 + t.getMinute();
    }

    // =====================================================================
    //  장소 추가 / 수정 / 삭제 / 숙소
    // =====================================================================

    private void addPlace() {
        if (current == null) return;
        finishTyping(placeField);   // 한글 조합 중인 글자를 먼저 확정
        String query = placeField.getText().trim();
        if (query.isEmpty()) {
            showError("장소 이름을 입력하세요. (예: 경복궁)");
            return;
        }
        Trip trip = current;
        searchPlace(query, found -> {
            found.setCategory("관광");
            if (showPlaceForm(found, "장소 추가")) {
                trip.addPlace(found);
                placeField.setText("");
                refreshTripView();
            }
        });
    }

    private void editPlace() {
        Place p = getSelectedPlace();
        if (p == null) return;
        if (showPlaceForm(p, "장소 수정")) {
            current.invalidateItinerary();   // 체류 시간이 바뀌면 일정을 다시 만들어야 한다
            refreshTripView();
        }
    }

    private void deletePlace() {
        Place p = getSelectedPlace();
        if (p == null) return;
        int answer = JOptionPane.showConfirmDialog(this,
                "'" + p.getName() + "' 을(를) 삭제할까요?", "장소 삭제", JOptionPane.YES_NO_OPTION);
        if (answer == JOptionPane.YES_OPTION) {
            current.removePlace(current.getPlaces().indexOf(p));
            refreshTripView();
        }
    }

    private void setLodging() {
        if (current == null) return;
        String query = JOptionPane.showInputDialog(this,
                "숙소 이름이나 주소를 입력하세요.\n(비워 두고 확인을 누르면 숙소 없음으로 바뀝니다)\n"
                        + "숙소를 정하면 매일 숙소에서 출발해 숙소로 돌아오는 일정을 만듭니다.",
                current.getLodging() == null ? "" : current.getLodging().getName());
        if (query == null) return;   // 취소
        Trip trip = current;
        if (query.trim().isEmpty()) {
            trip.setLodging(null);
            refreshTripView();
            return;
        }
        searchPlace(query.trim(), found -> {
            int answer = JOptionPane.showConfirmDialog(this,
                    found.getName() + "\n" + found.getAddress() + "\n\n이곳을 숙소로 설정할까요?",
                    "숙소 설정", JOptionPane.YES_NO_OPTION);
            if (answer == JOptionPane.YES_OPTION) {
                found.setCategory("숙소");
                found.setStayMinutes(0);
                trip.setLodging(found);
                refreshTripView();
            }
        });
    }

    /** 표에서 선택된 장소 (없으면 안내하고 null) */
    private Place getSelectedPlace() {
        if (current == null) return null;
        int viewRow = placeTable.getSelectedRow();
        if (viewRow < 0) {
            showError("표에서 장소를 먼저 선택하세요.");
            return null;
        }
        // 정렬/필터 때문에 화면의 줄 번호와 실제 데이터 번호가 다를 수 있어 변환한다
        return placeModel.getPlaceAt(placeTable.convertRowIndexToModel(viewRow));
    }

    /**
     * 지도에서 장소를 검색한다. 인터넷 요청은 시간이 걸릴 수 있으므로
     * SwingWorker 로 뒤에서 실행하고(화면이 멈추지 않게), 끝나면 onFound 를 호출한다.
     * 못 찾으면 위도/경도를 직접 입력받는다.
     */
    private void searchPlace(String query, Consumer<Place> onFound) {
        setBusy("'" + query + "' 검색 중...");
        new SwingWorker<Place, Void>() {
            @Override
            protected Place doInBackground() throws Exception {
                return maps.searchPlace(query);
            }

            @Override
            protected void done() {
                setBusy(null);
                toFront();   // 입력 창이 메인 창 뒤로 숨지 않도록 메인 창을 맨 앞으로
                Place found = null;
                try {
                    found = get();
                } catch (ExecutionException e) {
                    showError("지도 검색 오류: " + e.getCause().getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                if (found == null) {
                    found = askCoordinates(query);
                }
                if (found != null) {
                    onFound.accept(found);
                }
            }
        }.execute();
    }

    /**
     * 텍스트 칸에서 한글을 조합 중이면(마지막 글자 밑줄 상태) 그 글자를 확정한다.
     * Mac 에서 조합 중에 대화상자를 띄우면 입력기가 꼬여 창이 멈춘 것처럼 보일 수 있다.
     */
    private static void finishTyping(JTextField field) {
        java.awt.im.InputContext ic = field.getInputContext();
        if (ic != null) {
            ic.endComposition();
        }
    }

    /** 검색에 실패했을 때 위도/경도를 직접 입력받는다. 취소하면 null. */
    private Place askCoordinates(String name) {
        JTextField lat = new JTextField();
        JTextField lng = new JTextField();
        JPanel form = new JPanel(new GridLayout(0, 2, 5, 5));
        form.add(new JLabel("위도 (예: 37.5796)"));
        form.add(lat);
        form.add(new JLabel("경도 (예: 126.9770)"));
        form.add(lng);
        JPanel panel = new JPanel(new BorderLayout(5, 10));
        panel.add(new JLabel("'" + name + "' 을(를) 찾지 못했습니다. 좌표를 직접 입력할 수 있습니다."),
                BorderLayout.NORTH);
        panel.add(form, BorderLayout.CENTER);

        while (true) {
            int answer = JOptionPane.showConfirmDialog(this, panel, "좌표 직접 입력",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) return null;
            try {
                return new Place(name, "직접 입력", Double.parseDouble(lat.getText().trim()),
                        Double.parseDouble(lng.getText().trim()), 60, "기타", "");
            } catch (NumberFormatException e) {
                showError("위도와 경도는 숫자로 입력하세요.");
            }
        }
    }

    /** 장소 정보 입력 창 (추가/수정 공용). 확인을 누르면 place 에 값을 넣고 true. */
    private boolean showPlaceForm(Place place, String dialogTitle) {
        JTextField name = new JTextField(place.getName());
        JSpinner stay = new JSpinner(new SpinnerNumberModel(place.getStayMinutes(), 0, 1440, 10));
        JComboBox<String> category = new JComboBox<>(DEFAULT_CATEGORIES);
        category.setEditable(true);   // 목록에 없는 카테고리도 직접 입력 가능
        category.setSelectedItem(place.getCategory());
        JTextField memo = new JTextField(place.getMemo());

        JPanel form = new JPanel(new GridLayout(0, 2, 5, 5));
        form.add(new JLabel("이름"));
        form.add(name);
        form.add(new JLabel("주소"));
        form.add(new JLabel(place.getAddress()));
        form.add(new JLabel("머무를 시간(분)"));
        form.add(stay);
        form.add(new JLabel("카테고리"));
        form.add(category);
        form.add(new JLabel("메모"));
        form.add(memo);

        int answer = JOptionPane.showConfirmDialog(this, form, dialogTitle,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) return false;

        if (!name.getText().trim().isEmpty()) place.setName(name.getText().trim());
        place.setStayMinutes((Integer) stay.getValue());
        Object selected = category.getSelectedItem();
        String categoryText = selected == null ? "" : selected.toString().trim();
        place.setCategory(categoryText.isEmpty() ? "기타" : categoryText);
        place.setMemo(memo.getText().trim());
        return true;
    }

    // =====================================================================
    //  일정 만들기
    // =====================================================================

    private void buildItinerary() {
        if (current == null) return;
        if (current.getPlaces().isEmpty()) {
            showError("먼저 [장소] 탭에서 장소를 추가하세요.");
            return;
        }
        Trip trip = current;
        setBusy("이동 시간을 계산하고 동선을 최적화하는 중...");
        new SwingWorker<Itinerary, Void>() {
            @Override
            protected Itinerary doInBackground() throws Exception {
                return optimizer.buildItinerary(trip);
            }

            @Override
            protected void done() {
                setBusy(null);
                try {
                    Itinerary it = get();
                    trip.setItinerary(it);
                    refreshTripView();
                    if (!it.getUnscheduled().isEmpty()) {
                        StringBuilder names = new StringBuilder();
                        for (Place p : it.getUnscheduled()) {
                            names.append("\n - ").append(p.getName());
                        }
                        JOptionPane.showMessageDialog(TravelPlannerGui.this,
                                "시간이 부족해서 일정에 넣지 못한 장소가 있습니다." + names
                                        + "\n\n여행 일수나 하루 일정 시간을 늘리거나, 체류 시간을 줄여 보세요.",
                                "일정에서 빠진 장소", JOptionPane.WARNING_MESSAGE);
                    }
                } catch (ExecutionException e) {
                    showError("일정 만들기 실패: " + e.getCause().getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    // =====================================================================
    //  달력 날짜 클릭, 출발 임박 알림
    // =====================================================================

    /** 달력에서 날짜를 눌렀을 때: 그 날짜에 해당하는 여행의 일정을 보여 준다. */
    private void showDayDetail(LocalDate date) {
        StringBuilder text = new StringBuilder();
        for (Trip t : manager.searchByDate(date)) {
            long dayNumber = ChronoUnit.DAYS.between(t.getStartDate(), date) + 1;
            text.append("■ ").append(t.getTitle()).append(" - ").append(dayNumber).append("일차\n");
            Itinerary it = t.getItinerary();
            if (it == null) {
                text.append("   (아직 일정을 만들지 않았습니다)\n");
            } else {
                for (DayPlan day : it.getDays()) {
                    if (!day.getDate().equals(date)) continue;
                    if (day.getVisits().isEmpty()) {
                        text.append("   자유 시간\n");
                    }
                    for (Visit v : day.getVisits()) {
                        text.append("   ").append(Visit.formatTime(v.getArrivalMin())).append(" ~ ")
                                .append(Visit.formatTime(v.getDepartureMin())).append("  ")
                                .append(v.getPlace().getName())
                                .append(v.getPlace().isVisited() ? "  (완료)" : "").append("\n");
                    }
                }
            }
            text.append("\n");
        }
        if (text.length() == 0) {
            text.append("이 날짜에는 여행이 없습니다.");
        }
        JOptionPane.showMessageDialog(this, text.toString().trim(), date.toString(),
                JOptionPane.INFORMATION_MESSAGE);
    }

    /** 프로그램을 켰을 때: 출발이 3일 이내로 다가온 여행이 있으면 알림 창을 띄운다. */
    public void showUpcomingAlert() {
        StringBuilder text = new StringBuilder();
        LocalDate today = LocalDate.now();
        for (Trip t : manager.getAllTrips()) {
            long daysLeft = ChronoUnit.DAYS.between(today, t.getStartDate());
            if (daysLeft >= 0 && daysLeft <= 3) {
                text.append("• ").append(t.getTitle()).append(" : ")
                        .append(daysLeft == 0 ? "오늘 출발!" : "출발 " + daysLeft + "일 전")
                        .append(" (").append(t.getStartDate()).append(")");
                if (t.getPlaces().isEmpty()) {
                    text.append("\n    → 아직 장소를 추가하지 않았어요.");
                } else if (t.getItinerary() == null) {
                    text.append("\n    → 아직 일정을 만들지 않았어요.");
                }
                text.append("\n");
            }
        }
        if (text.length() > 0) {
            JOptionPane.showMessageDialog(this, "출발이 얼마 남지 않은 여행이 있습니다.\n\n" + text,
                    "출발 임박 알림", JOptionPane.WARNING_MESSAGE);
        }
    }

    // =====================================================================
    //  기타 도우미
    // =====================================================================

    /** "D-5", "D-DAY", "여행 중", "종료" 같은 표시 */
    private static String dDayText(Trip t) {
        LocalDate today = LocalDate.now();
        if (today.isAfter(t.getEndDate())) return "종료";
        if (!today.isBefore(t.getStartDate())) return "여행 중";
        long daysLeft = ChronoUnit.DAYS.between(today, t.getStartDate());
        return "D-" + daysLeft;
    }

    /** 오래 걸리는 작업 중에는 모래시계 커서 + 상태 표시. message 가 null 이면 작업 끝. */
    private void setBusy(String message) {
        boolean busy = message != null;
        setCursor(busy ? Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR) : Cursor.getDefaultCursor());
        for (JButton b : tripButtons) {
            b.setEnabled(!busy && current != null);
        }
        setStatus(message);
    }

    private void setStatus(String message) {
        String base = "지도: " + maps.getName();
        statusLabel.setText(message == null ? base : message);
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "알림", JOptionPane.WARNING_MESSAGE);
    }

    private void saveAndExit() {
        try {
            storage.save(manager);
        } catch (IOException e) {
            int answer = JOptionPane.showConfirmDialog(this,
                    "저장에 실패했습니다: " + e.getMessage() + "\n그래도 종료할까요?",
                    "저장 실패", JOptionPane.YES_NO_OPTION);
            if (answer != JOptionPane.YES_OPTION) return;
        }
        dispose();
        System.exit(0);
    }

    /** 여행 목록의 한 칸을 두 줄(제목 / 기간·D-day·장소 수)로 보여 주는 렌더러 */
    private static class TripCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            Trip t = (Trip) value;
            label.setText("<html><b>" + t.getTitle() + "</b> &nbsp;" + dDayText(t)
                    + "<br><small>" + t.getStartDate() + " ~ " + t.getEndDate()
                    + " · 장소 " + t.getPlaces().size() + "곳"
                    + (t.getItinerary() == null ? "" : " · 일정 있음") + "</small></html>");
            label.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
            return label;
        }
    }
}
