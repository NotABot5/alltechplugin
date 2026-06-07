import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.table.JBTable;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.io.File;
import java.util.List;

/**
 * Dialog showing all locations where a variable changed its value.
 */
public class VariableChangesDialog extends DialogWrapper {

    private final String variableName;
    private final List<TimelineReader.VariableChange> changes;
    private final JBTable table;

    public VariableChangesDialog(@Nullable Project project, @NotNull String variableName,
                                 @NotNull List<TimelineReader.VariableChange> changes) {
        super(project, false); // non-modal
        this.variableName = variableName;
        this.changes = changes;

        this.table = new JBTable(new VariableChangesTableModel());
        setupTable();

        setTitle("Variable Changes: " + variableName);
        setModal(false);
        init();
    }

    private void setupTable() {
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.setRowHeight(25);
        table.getTableHeader().setReorderingAllowed(false);

        // Custom cell renderer for better formatting
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);

                if (column == 0) { // File column - show only filename
                    String fullPath = (String) value;
                    setText(new File(fullPath).getName());
                    setToolTipText(fullPath);
                } else if (column == 3 || column == 4) { // Value columns
                    setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
                }

                return c;
            }
        };

        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }

        // Set preferred column widths
        table.getColumnModel().getColumn(0).setPreferredWidth(150); // File
        table.getColumnModel().getColumn(1).setPreferredWidth(60);  // Line
        table.getColumnModel().getColumn(2).setPreferredWidth(80);  // Iteration
        table.getColumnModel().getColumn(3).setPreferredWidth(150); // Value Before
        table.getColumnModel().getColumn(4).setPreferredWidth(150); // Value After
    }

    @Override
    protected JComponent createCenterPanel() {
        JPanel mainPanel = new JPanel(new BorderLayout());
        mainPanel.setBorder(JBUI.Borders.empty(10));

        // Header
        JLabel headerLabel = new JLabel(String.format(
                "<html><b>Found %d change%s for variable '%s'</b></html>",
                changes.size(), changes.size() == 1 ? "" : "s", variableName));
        headerLabel.setBorder(JBUI.Borders.empty(0, 0, 10, 0));
        mainPanel.add(headerLabel, BorderLayout.NORTH);

        // Table
        JBScrollPane scrollPane = new JBScrollPane(table);
        scrollPane.setPreferredSize(new Dimension(700, 400));
        mainPanel.add(scrollPane, BorderLayout.CENTER);

        return mainPanel;
    }

    @Override
    protected Action @NotNull [] createActions() {
        return new Action[]{getCancelAction()};
    }

    private class VariableChangesTableModel extends AbstractTableModel {
        private final String[] columnNames = {"File", "Line", "Iteration", "Value Before", "Value After"};

        @Override
        public int getRowCount() {
            return changes.size();
        }

        @Override
        public int getColumnCount() {
            return columnNames.length;
        }

        @Override
        public String getColumnName(int column) {
            return columnNames[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            TimelineReader.VariableChange change = changes.get(rowIndex);
            switch (columnIndex) {
                case 0: return change.file;
                case 1: return change.line;
                case 2: return change.iteration;
                case 3: return change.valueBefore;
                case 4: return change.valueAfter;
                // Note: timestamp is not displayed but used for sorting
                default: return "";
            }
        }
    }
}