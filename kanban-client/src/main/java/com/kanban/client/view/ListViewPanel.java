package com.kanban.client.view;

import com.kanban.client.api.BoardApiClient;
import com.kanban.client.api.SearchAndExportApiClient;
import com.kanban.client.api.TaskApiClient;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.BulkTaskActionRequest;
import com.kanban.common.dto.CreateSavedFilterRequest;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.SavedFilterDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.enums.TaskPriority;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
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
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final JTextField searchField = new JTextField(14);
    private final JComboBox<String> priorityCombo = new JComboBox<>();
    private final JTextField dueBeforeField = new JTextField(9);
    private final JCheckBox includeArchivedCheck = new JCheckBox("Archived");
    private final JButton searchButton = new JButton("Filter");
    private final JButton clearButton = new JButton("Clear");
    private final JComboBox<SavedFilterDto> savedFilterCombo = new JComboBox<>();
    private final JButton applyFilterButton = new JButton("Apply Saved");
    private final JButton saveFilterButton = new JButton("Save Filter");
    private final JButton deleteFilterButton = new JButton("Delete Saved");
    private final JComboBox<TaskPriority> bulkPriorityCombo = new JComboBox<>(TaskPriority.values());
    private final JButton bulkPriorityButton = new JButton("Bulk Set Priority");
    private final JButton bulkArchiveButton = new JButton("Bulk Archive");
    private final JButton importCsvButton = new JButton("Import CSV");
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
    private TaskApiClient taskApiClient;
    private BoardApiClient boardApiClient;
    private Consumer<TaskDto> onTaskSelected;
    private List<TaskDto> renderedTasks = List.of();

    public void setTaskApiClient(TaskApiClient taskApiClient) {
        this.taskApiClient = taskApiClient;
    }

    public void setBoardApiClient(BoardApiClient boardApiClient) {
        this.boardApiClient = boardApiClient;
    }

    public void setOnTaskSelected(Consumer<TaskDto> onTaskSelected) {
        this.onTaskSelected = onTaskSelected;
    }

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

        taskTable.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        taskTable.setAutoCreateRowSorter(true);
        taskTable.setRowSorter(new TableRowSorter<>(tableModel));
        taskTable.setFillsViewportHeight(true);

        savedFilterCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof SavedFilterDto f) {
                    setText(f.name());
                }
                return this;
            }
        });

        add(buildToolbar(), BorderLayout.NORTH);
        add(new JScrollPane(taskTable), BorderLayout.CENTER);
        add(summaryLabel, BorderLayout.SOUTH);

        wireActions();
        loadSavedFilters();
    }

    private JPanel buildToolbar() {
        JPanel toolbar = new JPanel(new BorderLayout(8, 4));
        JPanel topRow = new JPanel(new BorderLayout(8, 4));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.add(new JLabel("Search:"));
        left.add(searchField);
        left.add(new JLabel("Priority:"));
        left.add(priorityCombo);
        left.add(new JLabel("Due <=:"));
        left.add(dueBeforeField);
        left.add(includeArchivedCheck);
        left.add(searchButton);
        left.add(clearButton);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.add(importCsvButton);
        right.add(exportCsvButton);
        right.add(exportPdfButton);

        topRow.add(left, BorderLayout.WEST);
        topRow.add(right, BorderLayout.EAST);

        JPanel savedRow = new JPanel(new BorderLayout(8, 0));
        JPanel savedLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        savedLeft.add(new JLabel("Saved Filters:"));
        savedLeft.add(savedFilterCombo);
        savedLeft.add(applyFilterButton);
        savedLeft.add(saveFilterButton);
        savedLeft.add(deleteFilterButton);

        JPanel bulkRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        bulkRight.add(bulkPriorityCombo);
        bulkRight.add(bulkPriorityButton);
        bulkRight.add(bulkArchiveButton);

        savedRow.add(savedLeft, BorderLayout.WEST);
        savedRow.add(bulkRight, BorderLayout.EAST);

        toolbar.add(topRow, BorderLayout.NORTH);
        toolbar.add(savedRow, BorderLayout.SOUTH);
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
            dueBeforeField.setText("");
            includeArchivedCheck.setSelected(false);
            reload();
        });
        includeArchivedCheck.addActionListener(e -> reload());
        dueBeforeField.addActionListener(e -> reload());
        applyFilterButton.addActionListener(e -> applySelectedSavedFilter());
        saveFilterButton.addActionListener(e -> saveCurrentFilter());
        deleteFilterButton.addActionListener(e -> deleteSelectedSavedFilter());
        bulkPriorityButton.addActionListener(e -> runBulkAction(BulkTaskActionRequest.Action.SET_PRIORITY));
        bulkArchiveButton.addActionListener(e -> runBulkAction(BulkTaskActionRequest.Action.ARCHIVE));
        taskTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && onTaskSelected != null) {
                    int viewRow = taskTable.getSelectedRow();
                    if (viewRow >= 0) {
                        int modelRow = taskTable.convertRowIndexToModel(viewRow);
                        if (modelRow >= 0 && modelRow < renderedTasks.size()) {
                            onTaskSelected.accept(renderedTasks.get(modelRow));
                        }
                    }
                }
            }
        });
        importCsvButton.addActionListener(e -> importCsvTasks());
        exportCsvButton.addActionListener(e -> exportReport(true));
        exportPdfButton.addActionListener(e -> exportReport(false));
    }

    private void importCsvTasks() {
        if (currentProject == null || boardApiClient == null) {
            onError.accept("Select a project first.");
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Import Tasks from CSV (Headers: Title, Description, Priority, Due Date, Estimated Hours)");
        chooser.setFileFilter(new FileNameExtensionFilter("CSV files", "csv"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = chooser.getSelectedFile();
        Long projectId = currentProject.id();
        importCsvButton.setEnabled(false);

        new SwingWorker<List<TaskDto>, Void>() {
            @Override
            protected List<TaskDto> doInBackground() throws Exception {
                List<BoardDto> boards = boardApiClient.listBoards(accessToken, projectId, false);
                if (boards.isEmpty()) {
                    throw new IllegalStateException("Create a board in this project before importing CSV tasks.");
                }
                Long targetBoardId = boards.get(0).id();
                byte[] bytes = Files.readAllBytes(file.toPath());
                return searchAndExportApiClient.importCsv(accessToken, projectId, targetBoardId, file.getName(), bytes);
            }

            @Override
            protected void done() {
                importCsvButton.setEnabled(true);
                try {
                    List<TaskDto> imported = get();
                    onInfo.accept("Imported " + imported.size() + " task(s) from " + file.getName());
                    reload();
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("CSV import failed: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void runBulkAction(BulkTaskActionRequest.Action action) {
        if (currentProject == null || taskApiClient == null) {
            onError.accept("Select a project first.");
            return;
        }
        int[] selectedViewRows = taskTable.getSelectedRows();
        if (selectedViewRows == null || selectedViewRows.length == 0) {
            onError.accept("Select one or more tasks in the table first.");
            return;
        }
        List<Long> ids = new ArrayList<>();
        for (int viewRow : selectedViewRows) {
            int modelRow = taskTable.convertRowIndexToModel(viewRow);
            if (modelRow >= 0 && modelRow < renderedTasks.size()) {
                ids.add(renderedTasks.get(modelRow).id());
            }
        }
        TaskPriority prio = action == BulkTaskActionRequest.Action.SET_PRIORITY
                ? (TaskPriority) bulkPriorityCombo.getSelectedItem()
                : null;
        BulkTaskActionRequest request = new BulkTaskActionRequest(ids, action, prio, null, null);
        Long projectId = currentProject.id();
        bulkPriorityButton.setEnabled(false);
        bulkArchiveButton.setEnabled(false);
        new SwingWorker<List<TaskDto>, Void>() {
            @Override
            protected List<TaskDto> doInBackground() {
                return taskApiClient.bulkAction(accessToken, projectId, request);
            }

            @Override
            protected void done() {
                bulkPriorityButton.setEnabled(true);
                bulkArchiveButton.setEnabled(true);
                try {
                    List<TaskDto> updated = get();
                    onInfo.accept("Applied " + action + " to " + updated.size() + " task(s).");
                    reload();
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Bulk action failed: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void loadSavedFilters() {
        new SwingWorker<List<SavedFilterDto>, Void>() {
            @Override
            protected List<SavedFilterDto> doInBackground() {
                return searchAndExportApiClient.listSavedFilters(accessToken);
            }

            @Override
            protected void done() {
                try {
                    savedFilterCombo.removeAllItems();
                    for (SavedFilterDto filter : get()) {
                        if (currentProject == null || filter.projectId() == null
                                || filter.projectId().equals(currentProject.id())) {
                            savedFilterCombo.addItem(filter);
                        }
                    }
                } catch (Exception ignored) {
                    // Filter dropdown stays empty if offline or unpopulated
                }
            }
        }.execute();
    }

    private void applySelectedSavedFilter() {
        SavedFilterDto selected = (SavedFilterDto) savedFilterCombo.getSelectedItem();
        if (selected == null) {
            onError.accept("Select a saved filter first.");
            return;
        }
        try {
            JsonNode root = objectMapper.readTree(selected.filterCriteriaJson());
            String query = root.has("query") && root.get("query").isString() ? root.get("query").asString() : "";
            String prio = root.has("priority") && root.get("priority").isString() ? root.get("priority").asString() : "ALL";
            searchField.setText(query);
            priorityCombo.setSelectedItem(prio);
            reload();
        } catch (Exception ex) {
            onError.accept("Invalid saved filter JSON: " + ex.getMessage());
        }
    }

    private void saveCurrentFilter() {
        String name = JOptionPane.showInputDialog(this, "Filter Name:", "Save Filter", JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) {
            return;
        }
        Map<String, String> criteria = new LinkedHashMap<>();
        criteria.put("query", searchField.getText() != null ? searchField.getText().trim() : "");
        criteria.put("priority", String.valueOf(priorityCombo.getSelectedItem()));
        String json = objectMapper.writeValueAsString(criteria);
        Long projectId = currentProject != null ? currentProject.id() : null;

        saveFilterButton.setEnabled(false);
        new SwingWorker<SavedFilterDto, Void>() {
            @Override
            protected SavedFilterDto doInBackground() {
                return searchAndExportApiClient.createSavedFilter(
                        accessToken, new CreateSavedFilterRequest(projectId, name.trim(), json));
            }

            @Override
            protected void done() {
                saveFilterButton.setEnabled(true);
                try {
                    SavedFilterDto created = get();
                    onInfo.accept("Saved filter '" + created.name() + "'.");
                    loadSavedFilters();
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to save filter: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void deleteSelectedSavedFilter() {
        SavedFilterDto selected = (SavedFilterDto) savedFilterCombo.getSelectedItem();
        if (selected == null) {
            onError.accept("Select a saved filter to delete.");
            return;
        }
        deleteFilterButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                searchAndExportApiClient.deleteSavedFilter(accessToken, selected.id());
                return null;
            }

            @Override
            protected void done() {
                deleteFilterButton.setEnabled(true);
                try {
                    get();
                    onInfo.accept("Deleted saved filter '" + selected.name() + "'.");
                    loadSavedFilters();
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to delete filter: " + cause.getMessage());
                }
            }
        }.execute();
    }

    public void setProject(ProjectDto project) {
        this.currentProject = project;
        loadSavedFilters();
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
        LocalDate dueBefore;
        try {
            dueBefore = dueBeforeField.getText().isBlank() ? null : LocalDate.parse(dueBeforeField.getText().trim());
        } catch (Exception ex) {
            onError.accept("Invalid Due Before date format (use YYYY-MM-DD).");
            return;
        }
        boolean includeArchived = includeArchivedCheck.isSelected();

        searchButton.setEnabled(false);
        new SwingWorker<PagedTaskResponse, Void>() {
            @Override
            protected PagedTaskResponse doInBackground() {
                return searchAndExportApiClient.searchProjectTasks(
                        accessToken, projectId, query, priority, dueBefore, includeArchived, 0, 200);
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
        this.renderedTasks = List.copyOf(rows);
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
