package com.kanban.client.view;

import com.kanban.client.api.SearchAndExportApiClient;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.enums.TaskPriority;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Sortable table list view with server-side search, priority filtering, and CSV/PDF export.
 */
public class ListViewPanel extends JPanel {

    private static final String[] COLUMNS = {
            "Key", "Title", "Type", "Status", "Priority", "Start Date", "Due Date", "Progress", "Blocked"
    };

    private final SearchAndExportApiClient searchAndExportApiClient;
    private final String accessToken;
    private final Consumer<String> onInfo;
    private final Consumer<String> onError;

    private final JTextField searchField = new JTextField(18);
    private final JComboBox<String> priorityCombo = new JComboBox<>();
    private final JButton searchButton = new JButton("Filter");
    private final JButton clearButton = new JButton("Clear");
    private final JButton exportCsvButton = new JButton("Export CSV");
    private final JButton exportPdfButton = new JButton("Export PDF");
    private final JLabel summaryLabel = new JLabel("Select a project to view tasks.");

    private final DefaultTableModel tableModel = new DefaultTableModel(COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable taskTable = new JTable(tableModel);

    private ProjectDto currentProject;

    public ListViewPanel(
            SearchAndExportApiClient searchAndExportApiClient,
            String accessToken,
            Consumer<String> onInfo,
            Consumer<String> onError
    ) {
        this.searchAndExportApiClient = searchAndExportApiClient;
        this.accessToken = accessToken;
        this.onInfo = onInfo;
        this.onError = onError;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        priorityCombo.addItem("ALL");
        for (TaskPriority priority : TaskPriority.values()) {
            priorityCombo.addItem(priority.name());
        }

        taskTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        taskTable.setAutoCreateRowSorter(true);
        taskTable.setRowSorter(new TableRowSorter<>(tableModel));
        taskTable.setFillsViewportHeight(true);

        add(buildToolbar(), BorderLayout.NORTH);
        add(new JScrollPane(taskTable), BorderLayout.CENTER);
        add(summaryLabel, BorderLayout.SOUTH);

        wireActions();
    }

    private JPanel buildToolbar() {
        JPanel toolbar = new JPanel(new BorderLayout(8, 4));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.add(new JLabel("Search:"));
        left.add(searchField);
        left.add(new JLabel("Priority:"));
        left.add(priorityCombo);
        left.add(searchButton);
        left.add(clearButton);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.add(exportCsvButton);
        right.add(exportPdfButton);

        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);
        return toolbar;
    }

    private void wireActions() {
        searchButton.addActionListener(e -> reload());
        searchField.addActionListener(e -> reload());
        priorityCombo.addActionListener(e -> {
            if (currentProject != null) {
                reload();
            }
        });
        clearButton.addActionListener(e -> {
            searchField.setText("");
            priorityCombo.setSelectedIndex(0);
            reload();
        });
        exportCsvButton.addActionListener(e -> exportReport(true));
        exportPdfButton.addActionListener(e -> exportReport(false));
    }

    public void setProject(ProjectDto project) {
        this.currentProject = project;
        reload();
    }

    public void reload() {
        if (currentProject == null) {
            tableModel.setRowCount(0);
            summaryLabel.setText("Select a project to view tasks.");
            return;
        }
        Long projectId = currentProject.id();
        String query = searchField.getText() == null ? null : searchField.getText().trim();
        String selectedPriority = (String) priorityCombo.getSelectedItem();
        TaskPriority priority = (selectedPriority != null && !"ALL".equals(selectedPriority))
                ? TaskPriority.valueOf(selectedPriority)
                : null;

        searchButton.setEnabled(false);
        new SwingWorker<PagedTaskResponse, Void>() {
            @Override
            protected PagedTaskResponse doInBackground() {
                return searchAndExportApiClient.searchProjectTasks(accessToken, projectId, query, priority, 0, 200);
            }

            @Override
            protected void done() {
                searchButton.setEnabled(true);
                try {
                    PagedTaskResponse response = get();
                    populateTable(response.content(), response.totalElements());
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to load task list: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void populateTable(List<TaskDto> items, long totalElements) {
        tableModel.setRowCount(0);
        List<TaskDto> rows = items != null ? items : new ArrayList<>();
        for (TaskDto task : rows) {
            tableModel.addRow(new Object[]{
                    task.taskKey(),
                    task.title(),
                    task.taskType() != null ? task.taskType().name() : "",
                    task.statusName() != null ? task.statusName() : task.statusCode(),
                    task.priority() != null ? task.priority().name() : "",
                    task.startDate() != null ? task.startDate().toString() : "",
                    task.dueDate() != null ? task.dueDate().toString() : "",
                    task.completionPercent() + "%",
                    task.blocked() ? "BLOCKED" : ""
            });
        }
        summaryLabel.setText("Showing " + rows.size() + " of " + totalElements + " task(s) in " + currentProject.name());
    }

    private void exportReport(boolean csv) {
        if (currentProject == null) {
            onError.accept("Select a project before exporting.");
            return;
        }
        String ext = csv ? "csv" : "pdf";
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Export Project Tasks (" + ext.toUpperCase() + ")");
        chooser.setFileFilter(new FileNameExtensionFilter(ext.toUpperCase() + " files", ext));
        chooser.setSelectedFile(new File(currentProject.projectKey().toLowerCase() + "-tasks." + ext));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        File target = chooser.getSelectedFile();
        if (!target.getName().toLowerCase().endsWith("." + ext)) {
            target = new File(target.getParentFile(), target.getName() + "." + ext);
        }
        File outputFile = target;
        Long projectId = currentProject.id();
        exportCsvButton.setEnabled(false);
        exportPdfButton.setEnabled(false);

        new SwingWorker<File, Void>() {
            @Override
            protected File doInBackground() throws Exception {
                byte[] bytes = csv
                        ? searchAndExportApiClient.exportCsv(accessToken, projectId)
                        : searchAndExportApiClient.exportPdf(accessToken, projectId);
                Files.write(outputFile.toPath(), bytes);
                return outputFile;
            }

            @Override
            protected void done() {
                exportCsvButton.setEnabled(true);
                exportPdfButton.setEnabled(true);
                try {
                    File saved = get();
                    onInfo.accept("Exported " + ext.toUpperCase() + " report to " + saved.getAbsolutePath());
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Export failed: " + cause.getMessage());
                }
            }
        }.execute();
    }
}
