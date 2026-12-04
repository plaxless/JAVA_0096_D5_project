import java.util.ArrayList;
import java.util.List;
import javax.swing.table.AbstractTableModel;

public class PlaceTableModel extends AbstractTableModel {
    private static final String[] COLUMNS = {"완료", "이름", "카테고리", "체류(분)", "주소", "메모"};

    private List<Place> places = new ArrayList<>();
    private Runnable onVisitedChanged;

    public void setPlaces(List<Place> places) {
        this.places = places;
        fireTableDataChanged();
    }

    public void setOnVisitedChanged(Runnable action) {
        this.onVisitedChanged = action;
    }

    public Place getPlaceAt(int row) {
        return places.get(row);
    }

    @Override
    public int getRowCount() { return places.size(); }

    @Override
    public int getColumnCount() { return COLUMNS.length; }

    @Override
    public String getColumnName(int column) { return COLUMNS[column]; }

    @Override
    public Class<?> getColumnClass(int column) {
        if (column == 0) return Boolean.class;
        if (column == 3) return Integer.class;
        return String.class;
    }

    @Override
    public boolean isCellEditable(int row, int column) {
        return column == 0;
    }

    @Override
    public Object getValueAt(int row, int column) {
        Place p = places.get(row);
        switch (column) {
            case 0: return p.isVisited();
            case 1: return p.getName();
            case 2: return p.getCategory();
            case 3: return p.getStayMinutes();
            case 4: return p.getAddress();
            default: return p.getMemo();
        }
    }

    @Override
    public void setValueAt(Object value, int row, int column) {
        if (column == 0) {
            places.get(row).setVisited((Boolean) value);
            fireTableCellUpdated(row, column);
            if (onVisitedChanged != null) onVisitedChanged.run();
        }
    }
}
