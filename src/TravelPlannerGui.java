import java.awt.BorderLayout;
import java.awt.Component;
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
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;

public class TravelPlannerGui extends JFrame {
    private static final String DATA_FILE = "data/trips.txt";
    private static final String ALL_CATEGORIES = "전체";
    private static final String[] DEFAULT_CATEGORIES = {"관광", "맛집", "카페", "쇼핑", "기타"};

    private final TripManager manager = new TripManager();
    private final FileStorage storage = new FileStorage(DATA_FILE);
    private final MapsService maps;
    private final RouteOptimizer optimizer;

    private Trip current;

    private final DefaultListModel<Trip> tripListModel = new DefaultListModel<>();
    private final JList<Trip> tripList = new JList<>(tripListModel);
    private final JTextField searchField = new JTextField();

    private final JLabel headerLabel = new JLabel(" ");
    private final JTabbedPane tabs = new JTabbedPane();

    private final JTextField placeField = new JTextField(18);
    private final PlaceTableModel placeModel = new PlaceTableModel();
    private final JTable placeTable = new JTable(placeModel);
    private final JComboBox<String> categoryFilter = new JComboBox<>();
    private final JProgressBar progressBar = new JProgressBar(0, 100);

    private final DefaultTableModel itineraryModel = new DefaultTableModel(
            new String[]{"일차", "날짜", "도착", "출발", "장소", "카테고리", "이동(분)"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JLabel itineraryInfo = new JLabel(" ");

    private final CalendarPanel calendarPanel = new CalendarPanel();

    private final JLabel statusLabel = new JLabel(" ");
    private final List<JButton> tripButtons = new ArrayList<>();
    private boolean updatingFilter;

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
        statusLabel.setText("지도: " + maps.getName());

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
        }
        MapsService maps = new OfflineMapsService();

        SwingUtilities.invokeLater(() -> {
            TravelPlannerGui frame = new TravelPlannerGui(maps);
            frame.setVisible(true);
        });
    }

    private void buildUi() {
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildTripListPanel(), buildDetailPanel());
        split.setDividerLocation(280);

        statusLabel.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        setLayout(new BorderLayout());
        add(split, BorderLayout.CENTER);
        add(statusLabel, BorderLayout.SOUTH);
    }

    private JPanel buildTripListPanel() {
        JPanel panel = new JPanel(new BorderLayout(5, 5));
        panel.setBorder(BorderFactory.createTitledBorder("내 여행"));

        JPanel searchPanel = new JPanel(new BorderLayout(5, 0));
        searchPanel.add(new JLabel("검색"), BorderLayout.WEST);
        searchPanel.add(searchField, BorderLayout.CENTER);
        searchField.setToolTipText("여행 이름, 지역, 장소 이름으로 검색");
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

    private JPanel buildDetailPanel() {
        headerLabel.setFont(headerLabel.getFont().deriveFont(Font.BOLD, 15f));
        headerLabel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        tabs.addTab("장소", buildPlacesTab());
        tabs.addTab("일정", buildItineraryTab());
        tabs.addTab("달력", calendarPanel);
        calendarPanel.setOnDayClicked(this::showDayDetail);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(headerLabel, BorderLayout.NORTH);
        panel.add(tabs, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildPlacesTab() {
        JButton addButton = new JButton("검색해서 추가");
        JButton lodgingButton = new JButton("숙소 설정");
        JButton editButton = new JButton("수정");
        JButton deleteButton = new JButton("삭제");
        addButton.addActionListener(e -> addPlace());
        placeField.addActionListener(e -> addPlace());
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

        placeTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        placeTable.setRowHeight(24);
        placeTable.getColumnModel().getColumn(0).setMaxWidth(50);
        placeTable.getColumnModel().getColumn(3).setMaxWidth(70);
        placeTable.getColumnModel().getColumn(4).setPreferredWidth(220);
        placeModel.setOnVisitedChanged(this::refreshProgress);
        placeTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && placeTable.columnAtPoint(e.getPoint()) != 0) {
                    editPlace();
                }
            }
        });
        placeTable.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DELETE) {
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

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        return panel;
    }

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
        calendarPanel.setData(manager.getAllTrips(), current);
        tripList.repaint();
    }

    private void refreshCategoryFilter() {
        updatingFilter = true;
        Object selected = categoryFilter.getSelectedItem();
        categoryFilter.removeAllItems();
        categoryFilter.addItem(ALL_CATEGORIES);
        if (current != null) {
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

    private void applyCategoryFilter() {
        if (current == null) {
            placeModel.setPlaces(new ArrayList<>());
            return;
        }
        String selected = (String) categoryFilter.getSelectedItem();
        if (selected == null || selected.equals(ALL_CATEGORIES)) {
            placeModel.setPlaces(current.getPlaces());
            return;
        }
        List<Place> filtered = new ArrayList<>();
        for (Place p : current.getPlaces()) {
            if (p.getCategory().equals(selected)) {
                filtered.add(p);
            }
        }
        placeModel.setPlaces(filtered);
    }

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
    }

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

    private static int parseTime(String text) {
        String s = text.trim();
        LocalTime t = LocalTime.parse(s.length() == 4 ? "0" + s : s);
        return t.getHour() * 60 + t.getMinute();
    }

    private void addPlace() {
        if (current == null) return;
        finishTyping(placeField);
        String query = placeField.getText().trim();
        if (query.isEmpty()) {
            showError("장소 이름을 입력하세요. (예: 경복궁)");
            return;
        }
        Place found = searchPlace(query);
        if (found == null) return;
        found.setCategory("관광");
        if (showPlaceForm(found, "장소 추가")) {
            current.addPlace(found);
            placeField.setText("");
            refreshTripView();
        }
    }

    private void editPlace() {
        Place p = getSelectedPlace();
        if (p == null) return;
        if (showPlaceForm(p, "장소 수정")) {
            current.invalidateItinerary();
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
        if (query == null) return;
        if (query.trim().isEmpty()) {
            current.setLodging(null);
            refreshTripView();
            return;
        }
        Place found = searchPlace(query.trim());
        if (found == null) return;
        int answer = JOptionPane.showConfirmDialog(this,
                found.getName() + "\n" + found.getAddress() + "\n\n이곳을 숙소로 설정할까요?",
                "숙소 설정", JOptionPane.YES_NO_OPTION);
        if (answer == JOptionPane.YES_OPTION) {
            found.setCategory("숙소");
            found.setStayMinutes(0);
            current.setLodging(found);
            refreshTripView();
        }
    }

    private Place getSelectedPlace() {
        if (current == null) return null;
        int viewRow = placeTable.getSelectedRow();
        if (viewRow < 0) {
            showError("표에서 장소를 먼저 선택하세요.");
            return null;
        }
        return placeModel.getPlaceAt(viewRow);
    }

    private Place searchPlace(String query) {
        Place found = null;
        try {
            found = maps.searchPlace(query);
        } catch (IOException e) {
            showError("지도 검색 오류: " + e.getMessage());
        }
        if (found == null) {
            found = askCoordinates(query);
        }
        return found;
    }

    private static void finishTyping(JTextField field) {
        java.awt.im.InputContext ic = field.getInputContext();
        if (ic != null) {
            ic.endComposition();
        }
    }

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

    private boolean showPlaceForm(Place place, String dialogTitle) {
        JTextField name = new JTextField(place.getName());
        JSpinner stay = new JSpinner(new SpinnerNumberModel(place.getStayMinutes(), 0, 1440, 10));
        JComboBox<String> category = new JComboBox<>(DEFAULT_CATEGORIES);
        category.setEditable(true);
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

    private void buildItinerary() {
        if (current == null) return;
        if (current.getPlaces().isEmpty()) {
            showError("먼저 [장소] 탭에서 장소를 추가하세요.");
            return;
        }
        Itinerary it;
        try {
            it = optimizer.buildItinerary(current);
        } catch (IOException e) {
            showError("일정 만들기 실패: " + e.getMessage());
            return;
        }
        current.setItinerary(it);
        refreshTripView();
        if (!it.getUnscheduled().isEmpty()) {
            String names = "";
            for (Place p : it.getUnscheduled()) {
                names += "\n - " + p.getName();
            }
            JOptionPane.showMessageDialog(this,
                    "시간이 부족해서 일정에 넣지 못한 장소가 있습니다." + names
                            + "\n\n여행 일수나 하루 일정 시간을 늘리거나, 체류 시간을 줄여 보세요.",
                    "일정에서 빠진 장소", JOptionPane.WARNING_MESSAGE);
        }
    }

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

    private static String dDayText(Trip t) {
        LocalDate today = LocalDate.now();
        if (today.isAfter(t.getEndDate())) return "종료";
        if (!today.isBefore(t.getStartDate())) return "여행 중";
        long daysLeft = ChronoUnit.DAYS.between(today, t.getStartDate());
        return "D-" + daysLeft;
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

    private static class TripCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            Trip t = (Trip) value;
            String text = t.getTitle() + "   " + dDayText(t);
            return super.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus);
        }
    }
}
