package com.kanban.client.view;

import com.kanban.client.api.AuthApiClient;
import com.kanban.client.api.BoardApiClient;
import com.kanban.client.api.TaskApiClient;
import com.kanban.client.cache.LocalCacheService;
import com.kanban.client.cache.SyncManager;
import com.kanban.client.command.CommandManager;
import com.kanban.client.command.UndoableCommand;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardColumnRequest;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.DuplicateBoardRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.ReorderBoardColumnsRequest;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.UpdateBoardColumnRequest;
import com.kanban.common.dto.WorkflowDto;
import com.kanban.common.dto.WorkflowStatusDto;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.TransferHandler;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Swing Kanban board canvas rendering project boards, ordered columns, color headers, and WIP limit controls.
 */
public class BoardViewPanel extends JPanel {

    private final BoardApiClient boardApiClient;
    private final TaskApiClient taskApiClient;
    private final String accessToken;
    private final Consumer<String> statusUpdater;
    private final Consumer<String> errorUpdater;

    private final JComboBox<BoardDto> boardCombo = new JComboBox<>();
    private final JCheckBox showArchivedBoardsCheck = new JCheckBox("Archived");
    private final JPanel columnsCanvas = new JPanel();
    private final JButton newBoardButton = new JButton("+ Board");
    private final JButton addColumnButton = new JButton("+ Column");
    private final JButton duplicateBoardButton = new JButton("Duplicate Board");
    private final JButton archiveBoardButton = new JButton("Archive Board");

    private ProjectDto currentProject;
    private boolean suppressingEvents;
    private CommandManager commandManager;
    private Runnable onCommandHistoryChanged;
    private Consumer<TaskDto> onTaskSelected;
    private LocalCacheService cacheService;
    private SyncManager syncManager;
    private final Map<Long, TaskDto> renderedTasksById = new HashMap<>();

    public void setCacheService(LocalCacheService cacheService) {
        this.cacheService = cacheService;
    }

    public void setSyncManager(SyncManager syncManager) {
        this.syncManager = syncManager;
    }

    public void setOnTaskSelected(Consumer<TaskDto> onTaskSelected) {
        this.onTaskSelected = onTaskSelected;
    }

    public void setCommandManager(CommandManager commandManager, Runnable onCommandHistoryChanged) {
        this.commandManager = commandManager;
        this.onCommandHistoryChanged = onCommandHistoryChanged;
    }

    public void reload() {
        if (currentProject != null) {
            BoardDto selected = (BoardDto) boardCombo.getSelectedItem();
            loadBoards(currentProject.id(), selected != null ? selected.id() : null);
        }
    }

    public BoardViewPanel(
            BoardApiClient boardApiClient,
            TaskApiClient taskApiClient,
            String accessToken,
            Consumer<String> statusUpdater,
            Consumer<String> errorUpdater
    ) {
        this.boardApiClient = boardApiClient;
        this.taskApiClient = taskApiClient;
        this.accessToken = accessToken;
        this.statusUpdater = statusUpdater;
        this.errorUpdater = errorUpdater;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        boardCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof BoardDto b) {
                    String suffix = b.archived() ? " [ARCHIVED]" : (b.template() ? " [TEMPLATE]" : "");
                    setText(b.name() + suffix);
                }
                return this;
            }
        });

        columnsCanvas.setLayout(new BoxLayout(columnsCanvas, BoxLayout.X_AXIS));
        columnsCanvas.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 4));

        add(buildToolbar(), BorderLayout.NORTH);
        add(new JScrollPane(columnsCanvas), BorderLayout.CENTER);
        wireActions();
    }

    private JPanel buildToolbar() {
        JPanel toolbar = new JPanel(new BorderLayout(8, 4));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.add(new JLabel("Board:"));
        boardCombo.setPreferredSize(new Dimension(220, 28));
        left.add(boardCombo);
        left.add(showArchivedBoardsCheck);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.add(newBoardButton);
        right.add(addColumnButton);
        right.add(duplicateBoardButton);
        right.add(archiveBoardButton);

        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);
        return toolbar;
    }

    private void wireActions() {
        boardCombo.addActionListener(e -> {
            if (!suppressingEvents) {
                renderSelectedBoard();
            }
        });
        newBoardButton.addActionListener(e -> promptCreateBoard());
        addColumnButton.addActionListener(e -> promptAddColumn());
        showArchivedBoardsCheck.addActionListener(e -> reload());
        duplicateBoardButton.addActionListener(e -> promptDuplicateBoard());
        archiveBoardButton.addActionListener(e -> toggleArchiveBoard());
    }

    public void setProject(ProjectDto project) {
        this.currentProject = project;
        columnsCanvas.removeAll();
        columnsCanvas.revalidate();
        columnsCanvas.repaint();
        if (project == null) {
            suppressingEvents = true;
            boardCombo.setModel(new DefaultComboBoxModel<>());
            suppressingEvents = false;
            return;
        }
        loadBoards(project.id(), null);
    }

    private void loadBoards(Long projectId, Long preferredBoardId) {
        runAsync(
                () -> {
                    boolean includeArchived = showArchivedBoardsCheck.isSelected();
                    try {
                        List<BoardDto> boards = boardApiClient.listBoards(
                                accessToken, projectId, includeArchived);
                        if (cacheService != null) {
                            boards.forEach(cacheService::cacheBoard);
                        }
                        return boards;
                    } catch (AuthApiClient.ApiException ex) {
                        if (ex.statusCode() == 0 && cacheService != null) {
                            return cacheService.listCachedBoards(projectId, includeArchived);
                        }
                        throw ex;
                    }
                },
                boards -> {
                    suppressingEvents = true;
                    boardCombo.setModel(new DefaultComboBoxModel<>(boards.toArray(BoardDto[]::new)));
                    if (preferredBoardId != null) {
                        for (int i = 0; i < boards.size(); i++) {
                            if (boards.get(i).id().equals(preferredBoardId)) {
                                boardCombo.setSelectedIndex(i);
                                break;
                            }
                        }
                    }
                    suppressingEvents = false;
                    renderSelectedBoard();
                    statusUpdater.accept("Loaded " + boards.size() + " board(s).");
                }
        );
    }

    private void renderSelectedBoard() {
        columnsCanvas.removeAll();
        BoardDto board = (BoardDto) boardCombo.getSelectedItem();
        if (board == null) {
            JLabel empty = new JLabel("No active boards for this project. Click '+ Board' to create one.");
            empty.setBorder(BorderFactory.createEmptyBorder(24, 16, 16, 16));
            columnsCanvas.add(empty);
            columnsCanvas.revalidate();
            columnsCanvas.repaint();
            return;
        }
        archiveBoardButton.setText(board.archived() ? "Restore Board" : "Archive Board");
        runAsync(
                () -> {
                    try {
                        List<TaskDto> tasks = taskApiClient.listBoardTasks(accessToken, board.id(), false);
                        if (cacheService != null) {
                            cacheService.cacheBoardTasks(board.id(), tasks);
                        }
                        return tasks;
                    } catch (AuthApiClient.ApiException ex) {
                        if (ex.statusCode() == 0 && cacheService != null) {
                            return cacheService.listCachedBoardTasks(board.id());
                        }
                        throw ex;
                    }
                },
                tasks -> renderBoardWithTasks(board, tasks)
        );
    }

    private void renderBoardWithTasks(BoardDto board, List<TaskDto> tasks) {
        columnsCanvas.removeAll();
        renderedTasksById.clear();
        for (TaskDto task : tasks) {
            renderedTasksById.put(task.id(), task);
        }
        Map<Long, List<TaskDto>> tasksByColumn = tasks.stream()
                .collect(Collectors.groupingBy(TaskDto::columnId));
        for (BoardColumnDto col : board.columns()) {
            List<TaskDto> colTasks = tasksByColumn.getOrDefault(col.id(), List.of());
            columnsCanvas.add(createColumnCard(board, col, colTasks));
            columnsCanvas.add(Box.createHorizontalStrut(10));
        }
        columnsCanvas.revalidate();
        columnsCanvas.repaint();
        statusUpdater.accept("Loaded board '" + board.name() + "' with " + tasks.size() + " task(s).");
    }

    private JPanel createColumnCard(BoardDto board, BoardColumnDto col, List<TaskDto> tasks) {
        JPanel card = new JPanel(new BorderLayout(6, 8));
        card.setPreferredSize(new Dimension(250, 420));
        card.setMaximumSize(new Dimension(250, Integer.MAX_VALUE));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(parseColor(col.colorHex()), 2),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));

        JPanel header = new JPanel(new BorderLayout(4, 2));
        JLabel nameLabel = new JLabel(col.name());
        nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 13f));
        String wipText = col.wipLimit() == null
                ? tasks.size() + " tasks"
                : tasks.size() + " / " + col.wipLimit() + " WIP";
        JLabel counterLabel = new JLabel(wipText);
        counterLabel.setFont(counterLabel.getFont().deriveFont(11f));
        if (col.wipLimit() != null && tasks.size() >= col.wipLimit()) {
            counterLabel.setForeground(new Color(220, 38, 38));
            counterLabel.setFont(counterLabel.getFont().deriveFont(Font.BOLD, 11f));
        }

        header.add(nameLabel, BorderLayout.NORTH);
        header.add(counterLabel, BorderLayout.SOUTH);

        JPanel taskListPanel = new JPanel();
        taskListPanel.setLayout(new BoxLayout(taskListPanel, BoxLayout.Y_AXIS));
        taskListPanel.setTransferHandler(new ColumnDropTransferHandler(board, col));
        for (TaskDto task : tasks) {
            taskListPanel.add(createTaskCard(board, task));
            taskListPanel.add(Box.createVerticalStrut(6));
        }
        taskListPanel.add(Box.createVerticalGlue());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        JButton addTaskButton = new JButton("+ Task");
        addTaskButton.addActionListener(e -> promptCreateTask(board, col));
        JButton wipButton = new JButton("Edit");
        wipButton.setToolTipText("Rename column or update WIP limit");
        wipButton.addActionListener(e -> promptUpdateColumnWip(board, col));
        JButton moveLeftBtn = new JButton("<");
        moveLeftBtn.setToolTipText("Move column left");
        moveLeftBtn.addActionListener(e -> reorderColumn(board, col, -1));
        JButton moveRightBtn = new JButton(">");
        moveRightBtn.setToolTipText("Move column right");
        moveRightBtn.addActionListener(e -> reorderColumn(board, col, 1));
        footer.add(addTaskButton);
        footer.add(wipButton);
        footer.add(moveLeftBtn);
        footer.add(moveRightBtn);

        card.add(header, BorderLayout.NORTH);
        card.add(new JScrollPane(taskListPanel), BorderLayout.CENTER);
        card.add(footer, BorderLayout.SOUTH);
        return card;
    }

    private JPanel createTaskCard(BoardDto board, TaskDto task) {
        JPanel item = new JPanel(new BorderLayout(4, 4));
        item.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));
        Color borderColor = task.blocked() ? new Color(220, 68, 68) : new Color(100, 116, 139, 120);
        item.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(borderColor, task.blocked() ? 2 : 1),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)
        ));

        String headerText = task.taskKey() + " · " + task.priority() + (task.blocked() ? " · BLOCKED" : "");
        JLabel keyLabel = new JLabel(headerText);
        keyLabel.setFont(keyLabel.getFont().deriveFont(Font.BOLD, 11f));
        if (task.blocked()) {
            keyLabel.setForeground(new Color(220, 68, 68));
        }

        JLabel titleLabel = new JLabel("<html>" + task.title() + "</html>");
        titleLabel.setFont(titleLabel.getFont().deriveFont(12f));

        JPanel bottom = new JPanel(new BorderLayout(4, 0));
        JLabel progressLabel = new JLabel(task.completionPercent() + "%");
        progressLabel.setFont(progressLabel.getFont().deriveFont(10f));
        JButton openButton = new JButton("Open");
        openButton.addActionListener(e -> {
            if (onTaskSelected != null) {
                onTaskSelected.accept(task);
            }
        });
        JButton moveButton = new JButton("Move");
        moveButton.addActionListener(e -> promptMoveTask(board, task));
        JPanel cardButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        cardButtons.add(openButton);
        cardButtons.add(moveButton);
        bottom.add(progressLabel, BorderLayout.WEST);
        bottom.add(cardButtons, BorderLayout.EAST);

        item.add(keyLabel, BorderLayout.NORTH);
        item.add(titleLabel, BorderLayout.CENTER);
        item.add(bottom, BorderLayout.SOUTH);
        item.setTransferHandler(new TaskCardTransferHandler(task));
        item.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && onTaskSelected != null) {
                    onTaskSelected.accept(task);
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1) {
                    TransferHandler handler = item.getTransferHandler();
                    if (handler != null) {
                        handler.exportAsDrag(item, e, TransferHandler.MOVE);
                    }
                }
            }
        });
        return item;
    }

    private void reorderColumn(BoardDto board, BoardColumnDto col, int delta) {
        List<BoardColumnDto> cols = board.columns();
        int idx = -1;
        for (int i = 0; i < cols.size(); i++) {
            if (cols.get(i).id().equals(col.id())) {
                idx = i;
                break;
            }
        }
        int targetIdx = idx + delta;
        if (idx < 0 || targetIdx < 0 || targetIdx >= cols.size()) {
            return;
        }
        List<Long> orderedIds = new ArrayList<>();
        for (BoardColumnDto c : cols) {
            orderedIds.add(c.id());
        }
        Long moving = orderedIds.remove(idx);
        orderedIds.add(targetIdx, moving);
        runAsync(
                () -> boardApiClient.reorderColumns(accessToken, board.id(),
                        new ReorderBoardColumnsRequest(orderedIds)),
                reordered -> loadBoards(currentProject.id(), board.id())
        );
    }

    private void promptCreateTask(BoardDto board, BoardColumnDto col) {
        JTextField titleField = new JTextField(22);
        JTextArea descArea = new JTextArea(3, 22);
        JComboBox<TaskType> typeCombo = new JComboBox<>(TaskType.values());
        JComboBox<TaskPriority> prioCombo = new JComboBox<>(TaskPriority.values());
        prioCombo.setSelectedItem(TaskPriority.MEDIUM);
        JTextField startField = new JTextField(12);
        JTextField dueField = new JTextField(12);
        JTextField estField = new JTextField(8);

        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Title:*"));
        form.add(titleField);
        form.add(new JLabel("Type:"));
        form.add(typeCombo);
        form.add(new JLabel("Priority:"));
        form.add(prioCombo);
        form.add(new JLabel("Start Date (YYYY-MM-DD):"));
        form.add(startField);
        form.add(new JLabel("Due Date (YYYY-MM-DD):"));
        form.add(dueField);
        form.add(new JLabel("Estimated Hours:"));
        form.add(estField);
        form.add(new JLabel("Description:"));
        form.add(new JScrollPane(descArea));

        int choice = JOptionPane.showConfirmDialog(
                this, form, "Create Task in " + col.name(), JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        String title = titleField.getText() == null ? "" : titleField.getText().trim();
        if (title.isEmpty()) {
            errorUpdater.accept("Task title is required.");
            return;
        }
        LocalDate start;
        LocalDate due;
        BigDecimal est;
        try {
            start = startField.getText().isBlank() ? null : LocalDate.parse(startField.getText().trim());
            due = dueField.getText().isBlank() ? null : LocalDate.parse(dueField.getText().trim());
            est = estField.getText().isBlank() ? null : new BigDecimal(estField.getText().trim());
        } catch (Exception ex) {
            errorUpdater.accept("Invalid date (use YYYY-MM-DD) or estimated hours.");
            return;
        }
        CreateTaskRequest req = new CreateTaskRequest(
                col.id(),
                null,
                title,
                descArea.getText().isBlank() ? null : descArea.getText().trim(),
                (TaskType) typeCombo.getSelectedItem(),
                (TaskPriority) prioCombo.getSelectedItem(),
                start,
                due,
                est,
                null,
                null,
                null,
                null,
                null
        );
        runAsync(
                () -> taskApiClient.createTask(accessToken, board.id(), req),
                created -> loadBoards(currentProject.id(), board.id())
        );
    }

    private void promptMoveTask(BoardDto board, TaskDto task) {
        BoardColumnDto[] cols = board.columns().toArray(BoardColumnDto[]::new);
        String[] names = board.columns().stream().map(BoardColumnDto::name).toArray(String[]::new);
        Object selectedName = JOptionPane.showInputDialog(
                this,
                "Move " + task.taskKey() + " to column:",
                "Move Task",
                JOptionPane.PLAIN_MESSAGE,
                null,
                names,
                names.length > 0 ? names[0] : null
        );
        if (selectedName == null) {
            return;
        }
        for (BoardColumnDto col : cols) {
            if (col.name().equals(selectedName.toString())) {
                executeMoveTask(board, task, col.id(), col.name());
                return;
            }
        }
    }

    private void executeMoveTask(BoardDto board, TaskDto task, Long targetColumnId, String targetColName) {
        Long originalColumnId = task.columnId();
        if (targetColumnId == null || targetColumnId.equals(originalColumnId)) {
            return;
        }
        if (commandManager != null && originalColumnId != null) {
            AtomicReference<TaskDto> latestTask = new AtomicReference<>(task);
            UndoableCommand moveCmd = new UndoableCommand() {
                @Override
                public void execute() {
                    TaskDto current = latestTask.get();
                    TaskDto updated = taskApiClient.moveTask(accessToken, current.id(),
                            new MoveTaskRequest(targetColumnId, null, current.version()));
                    latestTask.set(updated);
                }

                @Override
                public void undo() {
                    TaskDto current = latestTask.get();
                    TaskDto reverted = taskApiClient.moveTask(accessToken, current.id(),
                            new MoveTaskRequest(originalColumnId, null, current.version()));
                    latestTask.set(reverted);
                }

                @Override
                public String description() {
                    return "Move " + task.taskKey() + " to " + targetColName;
                }
            };
                    runAsync(
                            () -> {
                                try {
                                    commandManager.execute(moveCmd);
                                    return true;
                                } catch (AuthApiClient.ApiException ex) {
                                    if (ex.statusCode() == 0 && syncManager != null) {
                                        syncManager.enqueueMoveTask(task.id(),
                                                new MoveTaskRequest(targetColumnId, null, task.version()));
                                        return false;
                                    }
                                    throw ex;
                                }
                            },
                            syncedOnline -> {
                                if (Boolean.TRUE.equals(syncedOnline)) {
                                    if (onCommandHistoryChanged != null) {
                                        onCommandHistoryChanged.run();
                                    }
                                    loadBoards(currentProject.id(), board.id());
                                } else {
                                    statusUpdater.accept("Offline: queued move of " + task.taskKey() + " to " + targetColName);
                                }
                            }
                    );
                } else {
                    runAsync(
                            () -> {
                                MoveTaskRequest req = new MoveTaskRequest(targetColumnId, null, task.version());
                                try {
                                    taskApiClient.moveTask(accessToken, task.id(), req);
                                    return true;
                                } catch (AuthApiClient.ApiException ex) {
                                    if (ex.statusCode() == 0 && syncManager != null) {
                                        syncManager.enqueueMoveTask(task.id(), req);
                                        return false;
                                    }
                                    throw ex;
                                }
                            },
                            syncedOnline -> {
                                if (Boolean.TRUE.equals(syncedOnline)) {
                                    loadBoards(currentProject.id(), board.id());
                                } else {
                                    statusUpdater.accept("Offline: queued move of " + task.taskKey() + " to " + targetColName);
                                }
                            }
                    );
                }
    }

    private static final class TaskCardTransferHandler extends TransferHandler {
        private final TaskDto task;

        TaskCardTransferHandler(TaskDto task) {
            this.task = task;
        }

        @Override
        public int getSourceActions(JComponent c) {
            return MOVE;
        }

        @Override
        protected Transferable createTransferable(JComponent c) {
            return new StringSelection(String.valueOf(task.id()));
        }
    }

    private final class ColumnDropTransferHandler extends TransferHandler {
        private final BoardDto board;
        private final BoardColumnDto column;

        ColumnDropTransferHandler(BoardDto board, BoardColumnDto column) {
            this.board = board;
            this.column = column;
        }

        @Override
        public boolean canImport(TransferSupport support) {
            return support.isDataFlavorSupported(DataFlavor.stringFlavor);
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) {
                return false;
            }
            try {
                String idStr = (String) support.getTransferable().getTransferData(DataFlavor.stringFlavor);
                Long taskId = Long.parseLong(idStr.trim());
                TaskDto dragged = renderedTasksById.get(taskId);
                if (dragged == null || column.id().equals(dragged.columnId())) {
                    return false;
                }
                executeMoveTask(board, dragged, column.id(), column.name());
                return true;
            } catch (Exception ex) {
                return false;
            }
        }
    }

    private void promptCreateBoard() {
        if (currentProject == null) {
            errorUpdater.accept("Select a project first.");
            return;
        }
        Long projectId = currentProject.id();
        List<BoardDto> templates = new ArrayList<>();
        for (int i = 0; i < boardCombo.getItemCount(); i++) {
            BoardDto b = boardCombo.getItemAt(i);
            if (b != null && b.template() && !b.archived()) {
                templates.add(b);
            }
        }
        runAsync(
                () -> boardApiClient.listWorkflows(accessToken, projectId),
                workflows -> showCreateBoardDialog(projectId, workflows, templates)
        );
    }

    private void showCreateBoardDialog(Long projectId, List<WorkflowDto> workflows, List<BoardDto> templates) {
        JComboBox<String> templateCombo = new JComboBox<>();
        templateCombo.addItem("(New Board)");
        templates.forEach(t -> templateCombo.addItem("[TEMPLATE] " + t.name()));

        JComboBox<WorkflowDto> workflowCombo = new JComboBox<>(
                workflows != null ? workflows.toArray(WorkflowDto[]::new) : new WorkflowDto[0]);
        workflowCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof WorkflowDto wf) {
                    setText(wf.name() + (wf.template() ? " (Template)" : ""));
                }
                return this;
            }
        });

        JTextField nameField = new JTextField(20);
        JCheckBox markTemplateCheck = new JCheckBox("Mark as board template");

        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Source Template:"));
        form.add(templateCombo);
        form.add(new JLabel("Workflow:"));
        form.add(workflowCombo);
        form.add(new JLabel("Board Name:"));
        form.add(nameField);
        form.add(new JLabel(""));
        form.add(markTemplateCheck);

        if (JOptionPane.showConfirmDialog(this, form, "New Board",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            errorUpdater.accept("Board name is required.");
            return;
        }
        int selectedTemplateIdx = templateCombo.getSelectedIndex() - 1;
        if (selectedTemplateIdx >= 0 && selectedTemplateIdx < templates.size()) {
            BoardDto source = templates.get(selectedTemplateIdx);
            runAsync(
                    () -> boardApiClient.duplicateBoard(accessToken, source.id(), new DuplicateBoardRequest(name)),
                    created -> loadBoards(projectId, created.id())
            );
            return;
        }
        WorkflowDto selectedWf = (WorkflowDto) workflowCombo.getSelectedItem();
        Long workflowId = selectedWf != null ? selectedWf.id() : null;
        boolean template = markTemplateCheck.isSelected();
        runAsync(
                () -> boardApiClient.createBoard(accessToken, projectId,
                        new CreateBoardRequest(name, workflowId, template)),
                created -> loadBoards(projectId, created.id())
        );
    }

    private void promptDuplicateBoard() {
        BoardDto selected = (BoardDto) boardCombo.getSelectedItem();
        if (currentProject == null || selected == null) {
            errorUpdater.accept("Select a board to duplicate.");
            return;
        }
        String name = JOptionPane.showInputDialog(this, "New Board Name:", selected.name() + " Copy");
        if (name == null || name.isBlank()) {
            return;
        }
        runAsync(
                () -> boardApiClient.duplicateBoard(accessToken, selected.id(), new DuplicateBoardRequest(name.trim())),
                created -> loadBoards(currentProject.id(), created.id())
        );
    }

    private void toggleArchiveBoard() {
        BoardDto selected = (BoardDto) boardCombo.getSelectedItem();
        if (currentProject == null || selected == null) {
            errorUpdater.accept("Select a board first.");
            return;
        }
        runAsync(
                () -> boardApiClient.setArchived(accessToken, selected.id(), !selected.archived()),
                updated -> loadBoards(currentProject.id(), null)
        );
    }

    private void promptAddColumn() {
        BoardDto selected = (BoardDto) boardCombo.getSelectedItem();
        if (currentProject == null || selected == null) {
            errorUpdater.accept("Select a board first.");
            return;
        }
        Long projectId = currentProject.id();
        runAsync(
                () -> boardApiClient.listWorkflows(accessToken, projectId),
                workflows -> showAddColumnDialog(projectId, selected, workflows)
        );
    }

    private void showAddColumnDialog(Long projectId, BoardDto board, List<WorkflowDto> workflows) {
        List<WorkflowStatusDto> statuses = new ArrayList<>();
        if (workflows != null) {
            for (WorkflowDto wf : workflows) {
                if (wf.id().equals(board.workflowId()) && wf.statuses() != null) {
                    statuses.addAll(wf.statuses());
                    break;
                }
            }
            if (statuses.isEmpty() && !workflows.isEmpty() && workflows.get(0).statuses() != null) {
                statuses.addAll(workflows.get(0).statuses());
            }
        }
        if (statuses.isEmpty()) {
            errorUpdater.accept("Selected board workflow has no statuses.");
            return;
        }
        JComboBox<WorkflowStatusDto> statusCombo = new JComboBox<>(statuses.toArray(WorkflowStatusDto[]::new));
        statusCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof WorkflowStatusDto s) {
                    setText(s.name() + " (" + s.code() + ")");
                }
                return this;
            }
        });
        JTextField nameField = new JTextField(18);
        JTextField wipField = new JTextField(8);

        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Workflow Status:"));
        form.add(statusCombo);
        form.add(new JLabel("Column Name:"));
        form.add(nameField);
        form.add(new JLabel("WIP Limit (optional):"));
        form.add(wipField);

        if (JOptionPane.showConfirmDialog(this, form, "Add Column to " + board.name(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        WorkflowStatusDto status = (WorkflowStatusDto) statusCombo.getSelectedItem();
        String colName = nameField.getText() == null ? "" : nameField.getText().trim();
        if (status == null || colName.isEmpty()) {
            errorUpdater.accept("Workflow status and column name are required.");
            return;
        }
        Integer wipLimit;
        try {
            wipLimit = wipField.getText().isBlank() ? null : Integer.parseInt(wipField.getText().trim());
        } catch (NumberFormatException ex) {
            errorUpdater.accept("WIP limit must be a positive integer.");
            return;
        }
        runAsync(
                () -> boardApiClient.addColumn(accessToken, board.id(),
                        new CreateBoardColumnRequest(status.id(), colName, wipLimit)),
                added -> loadBoards(projectId, board.id())
        );
    }

    private void promptUpdateColumnWip(BoardDto board, BoardColumnDto col) {
        JTextField nameField = new JTextField(col.name(), 18);
        JTextField wipField = new JTextField(col.wipLimit() == null ? "" : String.valueOf(col.wipLimit()), 8);
        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Column Name:"));
        form.add(nameField);
        form.add(new JLabel("WIP Limit (blank = unlimited):"));
        form.add(wipField);

        if (JOptionPane.showConfirmDialog(this, form, "Edit Column '" + col.name() + "'",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        String newName = nameField.getText() == null ? "" : nameField.getText().trim();
        if (newName.isEmpty()) {
            errorUpdater.accept("Column name is required.");
            return;
        }
        Integer newLimit;
        try {
            newLimit = wipField.getText().isBlank() ? null : Integer.parseInt(wipField.getText().trim());
        } catch (NumberFormatException ex) {
            errorUpdater.accept("WIP limit must be a positive integer.");
            return;
        }
        runAsync(
                () -> boardApiClient.updateColumn(accessToken, board.id(), col.id(),
                        new UpdateBoardColumnRequest(newName, newLimit, col.version())),
                updated -> loadBoards(currentProject.id(), board.id())
        );
    }

    private Color parseColor(String hex) {
        try {
            return Color.decode(hex);
        } catch (Exception ignored) {
            return new Color(100, 116, 139);
        }
    }

    private <T> void runAsync(Supplier<T> task, Consumer<T> onSuccess) {
        SwingWorker<T, Void> worker = new SwingWorker<>() {
            @Override
            protected T doInBackground() {
                return task.get();
            }

            @Override
            protected void done() {
                try {
                    onSuccess.accept(get());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    errorUpdater.accept("Operation interrupted.");
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    errorUpdater.accept(cause != null && cause.getMessage() != null
                            ? cause.getMessage()
                            : "Board operation failed");
                }
            }
        };
        worker.execute();
    }
}
