package com.kanban.client.view;

import com.kanban.client.api.AuthApiClient;
import com.kanban.client.api.CollaborationApiClient;
import com.kanban.client.api.TaskApiClient;
import com.kanban.client.api.TenantApiClient;
import com.kanban.client.cache.SyncManager;
import com.kanban.common.dto.AttachmentDto;
import com.kanban.common.dto.ChecklistDto;
import com.kanban.common.dto.ChecklistItemDto;
import com.kanban.common.dto.CommentDto;
import com.kanban.common.dto.CreateChecklistItemRequest;
import com.kanban.common.dto.CreateChecklistRequest;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.CreateDependencyRequest;
import com.kanban.common.dto.CreateSubtaskRequest;
import com.kanban.common.dto.DependencyOverrideRequest;
import com.kanban.common.dto.LabelDto;
import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.SubtaskDto;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.TimeEntryDto;
import com.kanban.common.dto.UpdateCommentRequest;
import com.kanban.common.dto.UpdateSubtaskRequest;
import com.kanban.common.dto.UpdateTaskRequest;
import com.kanban.common.enums.DependencyType;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;

/**
 * Full task inspection dialog with Details editing, threaded Comments, Dependencies, and Time Tracking.
 */
public class TaskDetailDialog extends JDialog {

    private final TaskApiClient taskApiClient;
    private final CollaborationApiClient collaborationApiClient;
    private final TenantApiClient tenantApiClient;
    private final SyncManager syncManager;
    private final String accessToken;
    private final Runnable onTaskChanged;
    private final Consumer<String> onInfo;
    private final Consumer<String> onError;

    private TaskDto task;

    private final JLabel headerLabel = new JLabel();
    private final JTextField titleField = new JTextField(28);
    private final JTextArea descriptionArea = new JTextArea(4, 28);
    private final JComboBox<TaskPriority> priorityCombo = new JComboBox<>(TaskPriority.values());
    private final JComboBox<TaskType> typeCombo = new JComboBox<>(TaskType.values());
    private final JTextField startDateField = new JTextField(12);
    private final JTextField dueDateField = new JTextField(12);
    private final JTextField estHoursField = new JTextField(8);
    private final JTextField recurrenceCronField = new JTextField(16);
    private final JTextArea customFieldsArea = new JTextArea(3, 28);
    private final ObjectMapper jsonMapper = JsonMapper.builder().build();
    private final DefaultListModel<LabelDto> projectLabelsModel = new DefaultListModel<>();
    private final JList<LabelDto> projectLabelsList = new JList<>(projectLabelsModel);
    private final DefaultListModel<MemberDto> projectMembersModel = new DefaultListModel<>();
    private final JList<MemberDto> assigneesList = new JList<>(projectMembersModel);
    private final JList<MemberDto> watchersList = new JList<>(projectMembersModel);
    private final JButton saveDetailsButton = new JButton("Save Changes");

    private final DefaultListModel<CommentDto> commentListModel = new DefaultListModel<>();
    private final JList<CommentDto> commentList = new JList<>(commentListModel);
    private final JTextArea newCommentArea = new JTextArea(3, 30);
    private final JButton postCommentButton = new JButton("Post Comment");
    private final JButton replyCommentButton = new JButton("Reply Selected");
    private final JButton editCommentButton = new JButton("Edit Selected");
    private final JButton deleteCommentButton = new JButton("Delete Selected");

    private final DefaultListModel<TaskDependencyDto> depListModel = new DefaultListModel<>();
    private final JList<TaskDependencyDto> depList = new JList<>(depListModel);
    private final JTextField predecessorIdField = new JTextField(8);
    private final JComboBox<DependencyType> depTypeCombo = new JComboBox<>(DependencyType.values());
    private final JButton addDepButton = new JButton("Add Predecessor");
    private final JButton overrideDepButton = new JButton("Manager Override");
    private final JButton removeDepButton = new JButton("Remove Selected");

    private final DefaultListModel<String> timeListModel = new DefaultListModel<>();
    private final JButton startTimerButton = new JButton("Start Timer");
    private final JButton stopTimerButton = new JButton("Stop Timer");
    private final JTextField manualMinutesField = new JTextField("30", 6);
    private final JTextField manualNoteField = new JTextField(18);
    private final JButton logManualButton = new JButton("Log Manual");

    private final DefaultListModel<SubtaskDto> subtaskListModel = new DefaultListModel<>();
    private final JList<SubtaskDto> subtaskList = new JList<>(subtaskListModel);
    private final JTextField newSubtaskField = new JTextField(22);
    private final JButton addSubtaskButton = new JButton("Add Subtask");
    private final JButton toggleSubtaskButton = new JButton("Toggle Complete");
    private final JButton deleteSubtaskButton = new JButton("Delete");

    private final JComboBox<ChecklistDto> checklistCombo = new JComboBox<>();
    private final DefaultListModel<ChecklistItemDto> checklistItemModel = new DefaultListModel<>();
    private final JList<ChecklistItemDto> checklistItemList = new JList<>(checklistItemModel);
    private final JTextField newChecklistField = new JTextField(14);
    private final JButton createChecklistButton = new JButton("+ Checklist");
    private final JTextField newChecklistItemField = new JTextField(18);
    private final JButton addChecklistItemButton = new JButton("Add Item");
    private final JButton toggleChecklistItemButton = new JButton("Toggle Item");

    private final DefaultListModel<AttachmentDto> attachmentListModel = new DefaultListModel<>();
    private final JList<AttachmentDto> attachmentList = new JList<>(attachmentListModel);
    private final JButton uploadAttachmentButton = new JButton("Upload File");
    private final JButton downloadAttachmentButton = new JButton("Download");
    private final JButton deleteAttachmentButton = new JButton("Delete");

    public TaskDetailDialog(
            Frame owner,
            TaskApiClient taskApiClient,
            CollaborationApiClient collaborationApiClient,
            String accessToken,
            TaskDto task,
            Runnable onTaskChanged,
            Consumer<String> onError
    ) {
        this(owner, taskApiClient, collaborationApiClient, null, null,
                accessToken, task, onTaskChanged, onError, onError);
    }

    public TaskDetailDialog(
            Frame owner,
            TaskApiClient taskApiClient,
            CollaborationApiClient collaborationApiClient,
            TenantApiClient tenantApiClient,
            SyncManager syncManager,
            String accessToken,
            TaskDto task,
            Runnable onTaskChanged,
            Consumer<String> onInfo,
            Consumer<String> onError
    ) {
        super(owner, task.taskKey() + " — Task Workspace", true);
        this.taskApiClient = taskApiClient;
        this.collaborationApiClient = collaborationApiClient;
        this.tenantApiClient = tenantApiClient;
        this.syncManager = syncManager;
        this.accessToken = accessToken;
        this.task = task;
        this.onTaskChanged = onTaskChanged;
        this.onInfo = onInfo != null ? onInfo : onError;
        this.onError = onError;

        setSize(760, 560);
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        headerLabel.setFont(headerLabel.getFont().deriveFont(Font.BOLD, 14f));
        refreshHeader();

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Details", new JScrollPane(buildDetailsTab()));
        tabs.addTab("Subtasks", buildSubtasksTab());
        tabs.addTab("Checklists", buildChecklistsTab());
        tabs.addTab("Comments", buildCommentsTab());
        tabs.addTab("Dependencies", buildDependenciesTab());
        tabs.addTab("Attachments", buildAttachmentsTab());
        tabs.addTab("Time Tracking", buildTimeTrackingTab());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton duplicateButton = new JButton("Duplicate Task");
        JButton archiveButton = new JButton(task.archived() ? "Restore Task" : "Archive Task");
        JButton closeButton = new JButton("Close");
        duplicateButton.addActionListener(e -> duplicateCurrentTask(duplicateButton));
        archiveButton.addActionListener(e -> toggleArchiveCurrentTask(archiveButton));
        closeButton.addActionListener(e -> dispose());
        footer.add(duplicateButton);
        footer.add(archiveButton);
        footer.add(closeButton);

        root.add(headerLabel, BorderLayout.NORTH);
        root.add(tabs, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        populateDetailFields();
        loadProjectLabels();
        loadProjectMembers();
        loadSubtasks();
        loadChecklists();
        loadComments();
        loadDependencies();
        loadAttachments();
        loadTimeEntries();
    }

    private void refreshHeader() {
        String status = task.statusName() != null ? task.statusName() : task.statusCode();
        headerLabel.setText(task.taskKey() + " | Status: " + status
                + " | Progress: " + task.completionPercent() + "%"
                + (task.blocked() ? " | BLOCKED" : ""));
    }

    private void populateDetailFields() {
        titleField.setText(task.title());
        descriptionArea.setText(task.description() != null ? task.description() : "");
        priorityCombo.setSelectedItem(task.priority());
        typeCombo.setSelectedItem(task.taskType());
        startDateField.setText(task.startDate() != null ? task.startDate().toString() : "");
        dueDateField.setText(task.dueDate() != null ? task.dueDate().toString() : "");
        estHoursField.setText(task.estimatedHours() != null ? task.estimatedHours().toPlainString() : "");
        recurrenceCronField.setText(task.recurrenceCron() != null ? task.recurrenceCron() : "");
        customFieldsArea.setText(task.customFieldsJson() != null ? task.customFieldsJson() : "");
    }

    private JPanel buildDetailsTab() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;
        addField(panel, gbc, row++, "Title:", titleField);
        addField(panel, gbc, row++, "Priority:", priorityCombo);
        addField(panel, gbc, row++, "Type:", typeCombo);
        addField(panel, gbc, row++, "Start Date (YYYY-MM-DD):", startDateField);
        addField(panel, gbc, row++, "Due Date (YYYY-MM-DD):", dueDateField);
        addField(panel, gbc, row++, "Estimated Hours:", estHoursField);
        recurrenceCronField.setToolTipText("Optional Spring cron expression, e.g. 0 0 9 * * MON");
        addField(panel, gbc, row++, "Recurrence Cron:", recurrenceCronField);
        customFieldsArea.setLineWrap(true);
        customFieldsArea.setWrapStyleWord(true);
        customFieldsArea.setToolTipText("Optional JSON object, e.g. {\"sprint\":\"S12\"}");
        addField(panel, gbc, row++, "Custom Fields (JSON):", new JScrollPane(customFieldsArea));

        projectLabelsList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        projectLabelsList.setVisibleRowCount(3);
        projectLabelsList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof LabelDto label) {
                    setText(label.name() + " (" + label.colorHex() + ")");
                }
                return this;
            }
        });
        addField(panel, gbc, row++, "Labels (Ctrl+Click):", new JScrollPane(projectLabelsList));

        DefaultListCellRenderer memberRenderer = new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof MemberDto m) {
                    setText(m.fullName() + " (@" + m.username() + ")");
                }
                return this;
            }
        };
        assigneesList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        assigneesList.setVisibleRowCount(3);
        assigneesList.setCellRenderer(memberRenderer);
        watchersList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        watchersList.setVisibleRowCount(3);
        watchersList.setCellRenderer(memberRenderer);

        addField(panel, gbc, row++, "Assignees (Ctrl+Click):", new JScrollPane(assigneesList));
        addField(panel, gbc, row++, "Watchers (Ctrl+Click):", new JScrollPane(watchersList));

        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        panel.add(new JLabel("Description:"), gbc);

        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.weighty = 1;
        gbc.fill = GridBagConstraints.BOTH;
        descriptionArea.setLineWrap(true);
        descriptionArea.setWrapStyleWord(true);
        panel.add(new JScrollPane(descriptionArea), gbc);

        gbc.gridy = ++row;
        gbc.weighty = 0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.anchor = GridBagConstraints.EAST;
        panel.add(saveDetailsButton, gbc);

        saveDetailsButton.addActionListener(e -> saveDetails());
        return panel;
    }

    private void addField(JPanel panel, GridBagConstraints gbc, int row, String label, java.awt.Component comp) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        panel.add(new JLabel(label), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        panel.add(comp, gbc);
    }

    private JPanel buildCommentsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        commentList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof CommentDto c) {
                    String prefix = c.parentCommentId() != null ? "  [Reply -> #" + c.parentCommentId() + "] " : "";
                    String flags = (c.deleted() ? " [DELETED]" : "") + (c.edited() ? " (edited)" : "");
                    setText(prefix + "#" + c.id() + " " + c.authorFullName() + " (@" + c.authorUsername() + "): "
                            + c.body() + flags);
                }
                return this;
            }
        });

        JPanel compose = new JPanel(new BorderLayout(6, 6));
        newCommentArea.setLineWrap(true);
        newCommentArea.setWrapStyleWord(true);
        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        btnPanel.add(replyCommentButton);
        btnPanel.add(editCommentButton);
        btnPanel.add(deleteCommentButton);
        btnPanel.add(postCommentButton);

        compose.add(new JScrollPane(newCommentArea), BorderLayout.CENTER);
        compose.add(btnPanel, BorderLayout.SOUTH);

        panel.add(new JScrollPane(commentList), BorderLayout.CENTER);
        panel.add(compose, BorderLayout.SOUTH);

        postCommentButton.addActionListener(e -> postComment(null));
        replyCommentButton.addActionListener(e -> {
            CommentDto selected = commentList.getSelectedValue();
            if (selected == null) {
                onError.accept("Select a comment to reply to.");
                return;
            }
            postComment(selected.id());
        });
        editCommentButton.addActionListener(e -> editSelectedComment());
        deleteCommentButton.addActionListener(e -> deleteSelectedComment());
        return panel;
    }

    private JPanel buildDependenciesTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        depList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof TaskDependencyDto d) {
                    String status = d.overrideReason() != null && !d.overrideReason().isBlank()
                            ? " [OVERRIDDEN by @" + d.overrideApprovedByUsername() + ": " + d.overrideReason() + "]"
                            : (d.currentlyBlocking() ? " [BLOCKING]" : " [CLEAR]");
                    setText(d.predecessorTaskKey() + " -> " + d.successorTaskKey()
                            + " (" + d.dependencyType() + ")" + status);
                }
                return this;
            }
        });

        JPanel form = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        form.add(new JLabel("Predecessor Task ID:"));
        form.add(predecessorIdField);
        form.add(depTypeCombo);
        form.add(addDepButton);
        form.add(overrideDepButton);
        form.add(removeDepButton);

        panel.add(new JScrollPane(depList), BorderLayout.CENTER);
        panel.add(form, BorderLayout.SOUTH);

        addDepButton.addActionListener(e -> addDependency());
        overrideDepButton.addActionListener(e -> overrideSelectedDependency());
        removeDepButton.addActionListener(e -> removeSelectedDependency());
        return panel;
    }

    private JPanel buildTimeTrackingTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.add(startTimerButton);
        controls.add(stopTimerButton);
        controls.add(new JLabel("Minutes:"));
        controls.add(manualMinutesField);
        controls.add(new JLabel("Note:"));
        controls.add(manualNoteField);
        controls.add(logManualButton);

        panel.add(controls, BorderLayout.NORTH);
        panel.add(new JScrollPane(new JList<>(timeListModel)), BorderLayout.CENTER);

        startTimerButton.addActionListener(e -> runTimerAction(true));
        stopTimerButton.addActionListener(e -> runTimerAction(false));
        logManualButton.addActionListener(e -> logManualTime());
        return panel;
    }

    private void saveDetails() {
        String title = titleField.getText() == null ? "" : titleField.getText().trim();
        if (title.isEmpty()) {
            onError.accept("Task title is required.");
            return;
        }
        LocalDate start;
        LocalDate due;
        BigDecimal estHours;
        try {
            start = startDateField.getText().isBlank() ? null : LocalDate.parse(startDateField.getText().trim());
            due = dueDateField.getText().isBlank() ? null : LocalDate.parse(dueDateField.getText().trim());
            estHours = estHoursField.getText().isBlank() ? null : new BigDecimal(estHoursField.getText().trim());
        } catch (Exception ex) {
            onError.accept("Invalid date (use YYYY-MM-DD) or number format.");
            return;
        }

        List<Long> selectedLabelIds = projectLabelsList.getSelectedValuesList().stream()
                .map(LabelDto::id)
                .toList();
        if (projectLabelsModel.isEmpty() && task.labels() != null) {
            selectedLabelIds = task.labels().stream().map(LabelDto::id).toList();
        }
        List<Long> selectedAssigneeIds = projectMembersModel.isEmpty()
                ? task.assigneeIds()
                : assigneesList.getSelectedValuesList().stream().map(MemberDto::userId).toList();
        List<Long> selectedWatcherIds = projectMembersModel.isEmpty()
                ? task.watcherIds()
                : watchersList.getSelectedValuesList().stream().map(MemberDto::userId).toList();

        String recurrenceCron = recurrenceCronField.getText() == null || recurrenceCronField.getText().isBlank()
                ? null : recurrenceCronField.getText().trim();
        String customFieldsJson = customFieldsArea.getText() == null || customFieldsArea.getText().isBlank()
                ? null : customFieldsArea.getText().trim();
        if (customFieldsJson != null) {
            try {
                jsonMapper.readTree(customFieldsJson);
            } catch (Exception ex) {
                onError.accept("Custom Fields must be valid JSON: " + ex.getMessage());
                return;
            }
        }

        UpdateTaskRequest req = new UpdateTaskRequest(
                title,
                descriptionArea.getText(),
                (TaskType) typeCombo.getSelectedItem(),
                (TaskPriority) priorityCombo.getSelectedItem(),
                start,
                due,
                estHours,
                recurrenceCron,
                customFieldsJson,
                selectedAssigneeIds,
                selectedWatcherIds,
                selectedLabelIds,
                task.version()
        );
        saveDetailsButton.setEnabled(false);
        new SwingWorker<TaskDto, Void>() {
            private boolean queuedOffline;

            @Override
            protected TaskDto doInBackground() {
                try {
                    return taskApiClient.updateTask(accessToken, task.id(), req);
                } catch (AuthApiClient.ApiException ex) {
                    if (ex.statusCode() == 0 && syncManager != null) {
                        syncManager.enqueueUpdateTask(task.id(), req);
                        queuedOffline = true;
                        return null;
                    }
                    throw ex;
                }
            }

            @Override
            protected void done() {
                saveDetailsButton.setEnabled(true);
                try {
                    TaskDto updated = get();
                    if (queuedOffline) {
                        onInfo.accept("Server offline — queued task edit for sync.");
                        return;
                    }
                    task = updated;
                    refreshHeader();
                    populateDetailFields();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to update task", ex);
                }
            }
        }.execute();
    }

    private void loadProjectLabels() {
        if (tenantApiClient == null) {
            if (task.labels() != null) {
                for (LabelDto l : task.labels()) {
                    projectLabelsModel.addElement(l);
                }
            }
            return;
        }
        new SwingWorker<List<LabelDto>, Void>() {
            @Override
            protected List<LabelDto> doInBackground() {
                return tenantApiClient.listProjectLabels(accessToken, task.projectId());
            }

            @Override
            protected void done() {
                try {
                    List<LabelDto> all = get();
                    projectLabelsModel.clear();
                    for (LabelDto l : all) {
                        projectLabelsModel.addElement(l);
                    }
                    if (task.labels() != null && !task.labels().isEmpty()) {
                        java.util.Set<Long> attached = task.labels().stream()
                                .map(LabelDto::id)
                                .collect(java.util.stream.Collectors.toSet());
                        java.util.List<Integer> indices = new java.util.ArrayList<>();
                        for (int i = 0; i < all.size(); i++) {
                            if (attached.contains(all.get(i).id())) {
                                indices.add(i);
                            }
                        }
                        if (!indices.isEmpty()) {
                            projectLabelsList.setSelectedIndices(indices.stream().mapToInt(Integer::intValue).toArray());
                        }
                    }
                } catch (Exception ignored) {
                    // Keep existing task labels if project labels cannot be loaded
                }
            }
        }.execute();
    }

    private void loadProjectMembers() {
        if (tenantApiClient == null) {
            return;
        }
        new SwingWorker<List<MemberDto>, Void>() {
            @Override
            protected List<MemberDto> doInBackground() {
                return tenantApiClient.listProjectMembers(accessToken, task.projectId());
            }

            @Override
            protected void done() {
                try {
                    List<MemberDto> members = get();
                    projectMembersModel.clear();
                    for (MemberDto m : members) {
                        projectMembersModel.addElement(m);
                    }
                    selectMemberIndices(assigneesList, members, task.assigneeIds());
                    selectMemberIndices(watchersList, members, task.watcherIds());
                } catch (Exception ignored) {
                    // Keep existing assignee/watcher IDs if member list cannot be loaded
                }
            }
        }.execute();
    }

    private void selectMemberIndices(JList<MemberDto> targetList, List<MemberDto> all, List<Long> selectedIds) {
        if (selectedIds == null || selectedIds.isEmpty()) {
            return;
        }
        java.util.Set<Long> set = new java.util.HashSet<>(selectedIds);
        java.util.List<Integer> indices = new java.util.ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            if (set.contains(all.get(i).userId())) {
                indices.add(i);
            }
        }
        if (!indices.isEmpty()) {
            targetList.setSelectedIndices(indices.stream().mapToInt(Integer::intValue).toArray());
        }
    }

    private void loadComments() {
        new SwingWorker<List<CommentDto>, Void>() {
            @Override
            protected List<CommentDto> doInBackground() {
                return collaborationApiClient.listComments(accessToken, task.id());
            }

            @Override
            protected void done() {
                try {
                    commentListModel.clear();
                    for (CommentDto c : get()) {
                        commentListModel.addElement(c);
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to load comments", ex);
                }
            }
        }.execute();
    }

    private void postComment(Long parentCommentId) {
        String body = newCommentArea.getText() == null ? "" : newCommentArea.getText().trim();
        if (body.isEmpty()) {
            onError.accept("Enter a comment before posting.");
            return;
        }
        postCommentButton.setEnabled(false);
        CreateCommentRequest req = new CreateCommentRequest(parentCommentId, body);
        new SwingWorker<CommentDto, Void>() {
            private boolean queuedOffline;

            @Override
            protected CommentDto doInBackground() {
                try {
                    return collaborationApiClient.addComment(accessToken, task.id(), req);
                } catch (AuthApiClient.ApiException ex) {
                    if (ex.statusCode() == 0 && syncManager != null) {
                        syncManager.enqueueAddComment(task.id(), req);
                        queuedOffline = true;
                        return null;
                    }
                    throw ex;
                }
            }

            @Override
            protected void done() {
                postCommentButton.setEnabled(true);
                try {
                    get();
                    newCommentArea.setText("");
                    if (queuedOffline) {
                        onInfo.accept("Server offline — queued comment for sync.");
                    } else {
                        loadComments();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to post comment", ex);
                }
            }
        }.execute();
    }

    private void editSelectedComment() {
        CommentDto selected = commentList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select a comment to edit.");
            return;
        }
        String updated = JOptionPane.showInputDialog(this, "Edit Comment:", selected.body());
        if (updated == null || updated.isBlank()) {
            return;
        }
        new SwingWorker<CommentDto, Void>() {
            @Override
            protected CommentDto doInBackground() {
                return collaborationApiClient.updateComment(
                        accessToken, selected.id(), new UpdateCommentRequest(updated.trim(), selected.version()));
            }

            @Override
            protected void done() {
                try {
                    get();
                    loadComments();
                } catch (Exception ex) {
                    handleWorkerError("Failed to edit comment", ex);
                }
            }
        }.execute();
    }

    private void deleteSelectedComment() {
        CommentDto selected = commentList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select a comment to delete.");
            return;
        }
        new SwingWorker<CommentDto, Void>() {
            @Override
            protected CommentDto doInBackground() {
                return collaborationApiClient.deleteComment(accessToken, selected.id());
            }

            @Override
            protected void done() {
                try {
                    get();
                    loadComments();
                } catch (Exception ex) {
                    handleWorkerError("Failed to delete comment", ex);
                }
            }
        }.execute();
    }

    private void loadDependencies() {
        new SwingWorker<List<TaskDependencyDto>, Void>() {
            @Override
            protected List<TaskDependencyDto> doInBackground() {
                return collaborationApiClient.listTaskDependencies(accessToken, task.id());
            }

            @Override
            protected void done() {
                try {
                    depListModel.clear();
                    for (TaskDependencyDto d : get()) {
                        depListModel.addElement(d);
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to load dependencies", ex);
                }
            }
        }.execute();
    }

    private void addDependency() {
        long predId;
        try {
            predId = Long.parseLong(predecessorIdField.getText().trim());
        } catch (NumberFormatException ex) {
            onError.accept("Enter a valid numeric Predecessor Task ID.");
            return;
        }
        DependencyType type = (DependencyType) depTypeCombo.getSelectedItem();
        addDepButton.setEnabled(false);
        new SwingWorker<TaskDependencyDto, Void>() {
            @Override
            protected TaskDependencyDto doInBackground() {
                return collaborationApiClient.createDependency(
                        accessToken, new CreateDependencyRequest(predId, task.id(), type));
            }

            @Override
            protected void done() {
                addDepButton.setEnabled(true);
                try {
                    get();
                    predecessorIdField.setText("");
                    loadDependencies();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to add dependency", ex);
                }
            }
        }.execute();
    }

    private void overrideSelectedDependency() {
        TaskDependencyDto selected = depList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select a dependency first.");
            return;
        }
        String reason = JOptionPane.showInputDialog(this,
                "Override reason (min 5 chars, PM/Admin only):", "Manager Dependency Override", JOptionPane.PLAIN_MESSAGE);
        if (reason == null || reason.trim().length() < 5) {
            if (reason != null) {
                onError.accept("Override reason must be at least 5 characters.");
            }
            return;
        }
        overrideDepButton.setEnabled(false);
        new SwingWorker<TaskDependencyDto, Void>() {
            @Override
            protected TaskDependencyDto doInBackground() {
                return collaborationApiClient.recordDependencyOverride(
                        accessToken, selected.id(), new DependencyOverrideRequest(reason.trim()));
            }

            @Override
            protected void done() {
                overrideDepButton.setEnabled(true);
                try {
                    get();
                    loadDependencies();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to override dependency", ex);
                }
            }
        }.execute();
    }

    private void removeSelectedDependency() {
        TaskDependencyDto selected = depList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select a dependency first.");
            return;
        }
        removeDepButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                collaborationApiClient.deleteDependency(accessToken, selected.id());
                return null;
            }

            @Override
            protected void done() {
                removeDepButton.setEnabled(true);
                try {
                    get();
                    loadDependencies();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to delete dependency", ex);
                }
            }
        }.execute();
    }

    private void loadTimeEntries() {
        new SwingWorker<List<TimeEntryDto>, Void>() {
            @Override
            protected List<TimeEntryDto> doInBackground() {
                return collaborationApiClient.listTaskTimeEntries(accessToken, task.id());
            }

            @Override
            protected void done() {
                try {
                    timeListModel.clear();
                    for (TimeEntryDto entry : get()) {
                        String status = entry.running() ? "[RUNNING]" : entry.durationMinutes() + " min";
                        String note = entry.note() != null ? " — " + entry.note() : "";
                        timeListModel.addElement("@" + entry.username() + " | " + entry.entryType() + " | " + status + note);
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to load time entries", ex);
                }
            }
        }.execute();
    }

    private void runTimerAction(boolean start) {
        startTimerButton.setEnabled(false);
        stopTimerButton.setEnabled(false);
        new SwingWorker<TimeEntryDto, Void>() {
            @Override
            protected TimeEntryDto doInBackground() {
                return start
                        ? collaborationApiClient.startTimer(accessToken, task.id())
                        : collaborationApiClient.stopTimer(accessToken, task.id());
            }

            @Override
            protected void done() {
                startTimerButton.setEnabled(true);
                stopTimerButton.setEnabled(true);
                try {
                    get();
                    loadTimeEntries();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError(start ? "Failed to start timer" : "Failed to stop timer", ex);
                }
            }
        }.execute();
    }

    private void logManualTime() {
        int minutes;
        try {
            minutes = Integer.parseInt(manualMinutesField.getText().trim());
        } catch (NumberFormatException ex) {
            onError.accept("Enter a positive integer number of minutes.");
            return;
        }
        String note = manualNoteField.getText();
        ManualTimeEntryRequest req = new ManualTimeEntryRequest(Instant.now(), minutes, note);
        logManualButton.setEnabled(false);
        new SwingWorker<TimeEntryDto, Void>() {
            private boolean queuedOffline;

            @Override
            protected TimeEntryDto doInBackground() {
                try {
                    return collaborationApiClient.logManualTime(accessToken, task.id(), req);
                } catch (AuthApiClient.ApiException ex) {
                    if (ex.statusCode() == 0 && syncManager != null) {
                        syncManager.enqueueLogTime(task.id(), req);
                        queuedOffline = true;
                        return null;
                    }
                    throw ex;
                }
            }

            @Override
            protected void done() {
                logManualButton.setEnabled(true);
                try {
                    get();
                    manualNoteField.setText("");
                    if (queuedOffline) {
                        onInfo.accept("Server offline — queued time entry for sync.");
                    } else {
                        loadTimeEntries();
                        if (onTaskChanged != null) {
                            onTaskChanged.run();
                        }
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to log manual time", ex);
                }
            }
        }.execute();
    }

    private JPanel buildSubtasksTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        subtaskList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof SubtaskDto sub) {
                    setText((sub.completed() ? "[DONE] " : "[TODO] ") + sub.title());
                }
                return this;
            }
        });

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.add(newSubtaskField);
        controls.add(addSubtaskButton);
        controls.add(toggleSubtaskButton);
        controls.add(deleteSubtaskButton);

        panel.add(new JScrollPane(subtaskList), BorderLayout.CENTER);
        panel.add(controls, BorderLayout.SOUTH);

        addSubtaskButton.addActionListener(e -> createSubtask());
        toggleSubtaskButton.addActionListener(e -> toggleSelectedSubtask());
        deleteSubtaskButton.addActionListener(e -> deleteSelectedSubtask());
        return panel;
    }

    private JPanel buildChecklistsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        checklistCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof ChecklistDto c) {
                    setText(c.title() + " (" + c.items().size() + ")");
                }
                return this;
            }
        });
        checklistItemList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof ChecklistItemDto item) {
                    setText((item.completed() ? "[x] " : "[ ] ") + item.content());
                }
                return this;
            }
        });

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.add(new JLabel("Checklist:"));
        top.add(checklistCombo);
        top.add(newChecklistField);
        top.add(createChecklistButton);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        bottom.add(newChecklistItemField);
        bottom.add(addChecklistItemButton);
        bottom.add(toggleChecklistItemButton);

        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(checklistItemList), BorderLayout.CENTER);
        panel.add(bottom, BorderLayout.SOUTH);

        checklistCombo.addActionListener(e -> renderSelectedChecklistItems());
        createChecklistButton.addActionListener(e -> createChecklist());
        addChecklistItemButton.addActionListener(e -> addChecklistItem());
        toggleChecklistItemButton.addActionListener(e -> toggleSelectedChecklistItem());
        return panel;
    }

    private JPanel buildAttachmentsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        attachmentList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof AttachmentDto a) {
                    setText(a.originalFilename() + " (" + a.sizeBytes() + " bytes, @" + a.uploadedByUsername() + ")");
                }
                return this;
            }
        });

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.add(uploadAttachmentButton);
        controls.add(downloadAttachmentButton);
        controls.add(deleteAttachmentButton);

        panel.add(new JScrollPane(attachmentList), BorderLayout.CENTER);
        panel.add(controls, BorderLayout.SOUTH);

        uploadAttachmentButton.addActionListener(e -> uploadAttachment());
        downloadAttachmentButton.addActionListener(e -> downloadSelectedAttachment());
        deleteAttachmentButton.addActionListener(e -> deleteSelectedAttachment());
        return panel;
    }

    private void loadSubtasks() {
        new SwingWorker<List<SubtaskDto>, Void>() {
            @Override
            protected List<SubtaskDto> doInBackground() {
                return collaborationApiClient.listSubtasks(accessToken, task.id());
            }

            @Override
            protected void done() {
                try {
                    subtaskListModel.clear();
                    for (SubtaskDto sub : get()) {
                        subtaskListModel.addElement(sub);
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to load subtasks", ex);
                }
            }
        }.execute();
    }

    private void createSubtask() {
        String title = newSubtaskField.getText() == null ? "" : newSubtaskField.getText().trim();
        if (title.isEmpty()) {
            onError.accept("Enter a subtask title.");
            return;
        }
        addSubtaskButton.setEnabled(false);
        new SwingWorker<SubtaskDto, Void>() {
            @Override
            protected SubtaskDto doInBackground() {
                return collaborationApiClient.createSubtask(
                        accessToken, task.id(), new CreateSubtaskRequest(title, null, null));
            }

            @Override
            protected void done() {
                addSubtaskButton.setEnabled(true);
                try {
                    get();
                    newSubtaskField.setText("");
                    loadSubtasks();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to create subtask", ex);
                }
            }
        }.execute();
    }

    private void toggleSelectedSubtask() {
        SubtaskDto selected = subtaskList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select a subtask first.");
            return;
        }
        toggleSubtaskButton.setEnabled(false);
        new SwingWorker<SubtaskDto, Void>() {
            @Override
            protected SubtaskDto doInBackground() {
                return collaborationApiClient.updateSubtask(
                        accessToken,
                        task.id(),
                        selected.id(),
                        new UpdateSubtaskRequest(
                                selected.title(),
                                selected.assigneeId(),
                                selected.dueDate(),
                                !selected.completed(),
                                selected.version()
                        )
                );
            }

            @Override
            protected void done() {
                toggleSubtaskButton.setEnabled(true);
                try {
                    get();
                    loadSubtasks();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to update subtask", ex);
                }
            }
        }.execute();
    }

    private void deleteSelectedSubtask() {
        SubtaskDto selected = subtaskList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select a subtask first.");
            return;
        }
        deleteSubtaskButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                collaborationApiClient.deleteSubtask(accessToken, task.id(), selected.id());
                return null;
            }

            @Override
            protected void done() {
                deleteSubtaskButton.setEnabled(true);
                try {
                    get();
                    loadSubtasks();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to delete subtask", ex);
                }
            }
        }.execute();
    }

    private void loadChecklists() {
        new SwingWorker<List<ChecklistDto>, Void>() {
            @Override
            protected List<ChecklistDto> doInBackground() {
                return collaborationApiClient.listChecklists(accessToken, task.id());
            }

            @Override
            protected void done() {
                try {
                    ChecklistDto prev = (ChecklistDto) checklistCombo.getSelectedItem();
                    Long preferredId = prev != null ? prev.id() : null;
                    checklistCombo.removeAllItems();
                    List<ChecklistDto> list = get();
                    for (ChecklistDto c : list) {
                        checklistCombo.addItem(c);
                    }
                    if (preferredId != null) {
                        for (int i = 0; i < list.size(); i++) {
                            if (list.get(i).id().equals(preferredId)) {
                                checklistCombo.setSelectedIndex(i);
                                break;
                            }
                        }
                    }
                    renderSelectedChecklistItems();
                } catch (Exception ex) {
                    handleWorkerError("Failed to load checklists", ex);
                }
            }
        }.execute();
    }

    private void renderSelectedChecklistItems() {
        checklistItemModel.clear();
        ChecklistDto selected = (ChecklistDto) checklistCombo.getSelectedItem();
        if (selected != null && selected.items() != null) {
            for (ChecklistItemDto item : selected.items()) {
                checklistItemModel.addElement(item);
            }
        }
    }

    private void createChecklist() {
        String title = newChecklistField.getText() == null ? "" : newChecklistField.getText().trim();
        if (title.isEmpty()) {
            onError.accept("Enter a checklist title.");
            return;
        }
        createChecklistButton.setEnabled(false);
        new SwingWorker<ChecklistDto, Void>() {
            @Override
            protected ChecklistDto doInBackground() {
                return collaborationApiClient.createChecklist(
                        accessToken, task.id(), new CreateChecklistRequest(title));
            }

            @Override
            protected void done() {
                createChecklistButton.setEnabled(true);
                try {
                    get();
                    newChecklistField.setText("");
                    loadChecklists();
                } catch (Exception ex) {
                    handleWorkerError("Failed to create checklist", ex);
                }
            }
        }.execute();
    }

    private void addChecklistItem() {
        ChecklistDto selected = (ChecklistDto) checklistCombo.getSelectedItem();
        if (selected == null) {
            onError.accept("Create or select a checklist first.");
            return;
        }
        String content = newChecklistItemField.getText() == null ? "" : newChecklistItemField.getText().trim();
        if (content.isEmpty()) {
            onError.accept("Enter checklist item text.");
            return;
        }
        addChecklistItemButton.setEnabled(false);
        new SwingWorker<ChecklistItemDto, Void>() {
            @Override
            protected ChecklistItemDto doInBackground() {
                return collaborationApiClient.addChecklistItem(
                        accessToken, task.id(), selected.id(), new CreateChecklistItemRequest(content));
            }

            @Override
            protected void done() {
                addChecklistItemButton.setEnabled(true);
                try {
                    get();
                    newChecklistItemField.setText("");
                    loadChecklists();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to add checklist item", ex);
                }
            }
        }.execute();
    }

    private void toggleSelectedChecklistItem() {
        ChecklistDto checklist = (ChecklistDto) checklistCombo.getSelectedItem();
        ChecklistItemDto item = checklistItemList.getSelectedValue();
        if (checklist == null || item == null) {
            onError.accept("Select a checklist item first.");
            return;
        }
        toggleChecklistItemButton.setEnabled(false);
        new SwingWorker<ChecklistItemDto, Void>() {
            @Override
            protected ChecklistItemDto doInBackground() {
                return collaborationApiClient.setChecklistItemCompleted(
                        accessToken, task.id(), checklist.id(), item.id(), !item.completed());
            }

            @Override
            protected void done() {
                toggleChecklistItemButton.setEnabled(true);
                try {
                    get();
                    loadChecklists();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to update checklist item", ex);
                }
            }
        }.execute();
    }

    private void loadAttachments() {
        new SwingWorker<List<AttachmentDto>, Void>() {
            @Override
            protected List<AttachmentDto> doInBackground() {
                return collaborationApiClient.listAttachments(accessToken, task.id());
            }

            @Override
            protected void done() {
                try {
                    attachmentListModel.clear();
                    for (AttachmentDto a : get()) {
                        attachmentListModel.addElement(a);
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to load attachments", ex);
                }
            }
        }.execute();
    }

    private void uploadAttachment() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select Attachment to Upload");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = chooser.getSelectedFile();
        uploadAttachmentButton.setEnabled(false);
        new SwingWorker<AttachmentDto, Void>() {
            @Override
            protected AttachmentDto doInBackground() throws Exception {
                byte[] bytes = Files.readAllBytes(file.toPath());
                String probed = Files.probeContentType(file.toPath());
                return collaborationApiClient.uploadAttachment(
                        accessToken, task.id(), file.getName(), probed, bytes);
            }

            @Override
            protected void done() {
                uploadAttachmentButton.setEnabled(true);
                try {
                    get();
                    loadAttachments();
                } catch (Exception ex) {
                    handleWorkerError("Failed to upload attachment", ex);
                }
            }
        }.execute();
    }

    private void downloadSelectedAttachment() {
        AttachmentDto selected = attachmentList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select an attachment to download.");
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(selected.originalFilename()));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File target = chooser.getSelectedFile();
        downloadAttachmentButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                byte[] bytes = collaborationApiClient.downloadAttachment(accessToken, selected.id());
                Files.write(target.toPath(), bytes);
                return null;
            }

            @Override
            protected void done() {
                downloadAttachmentButton.setEnabled(true);
                try {
                    get();
                } catch (Exception ex) {
                    handleWorkerError("Failed to download attachment", ex);
                }
            }
        }.execute();
    }

    private void deleteSelectedAttachment() {
        AttachmentDto selected = attachmentList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select an attachment to delete.");
            return;
        }
        deleteAttachmentButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                collaborationApiClient.deleteAttachment(accessToken, selected.id());
                return null;
            }

            @Override
            protected void done() {
                deleteAttachmentButton.setEnabled(true);
                try {
                    get();
                    loadAttachments();
                } catch (Exception ex) {
                    handleWorkerError("Failed to delete attachment", ex);
                }
            }
        }.execute();
    }

    private void duplicateCurrentTask(JButton btn) {
        btn.setEnabled(false);
        new SwingWorker<TaskDto, Void>() {
            @Override
            protected TaskDto doInBackground() {
                return taskApiClient.duplicateTask(accessToken, task.id());
            }

            @Override
            protected void done() {
                btn.setEnabled(true);
                try {
                    get();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                    dispose();
                } catch (Exception ex) {
                    handleWorkerError("Failed to duplicate task", ex);
                }
            }
        }.execute();
    }

    private void toggleArchiveCurrentTask(JButton btn) {
        boolean targetArchived = !task.archived();
        btn.setEnabled(false);
        new SwingWorker<TaskDto, Void>() {
            @Override
            protected TaskDto doInBackground() {
                return taskApiClient.setArchived(accessToken, task.id(), targetArchived);
            }

            @Override
            protected void done() {
                btn.setEnabled(true);
                try {
                    task = get();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                    dispose();
                } catch (Exception ex) {
                    handleWorkerError("Failed to update archive state", ex);
                }
            }
        }.execute();
    }

    private void handleWorkerError(String prefix, Exception ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        onError.accept(prefix + ": " + cause.getMessage());
    }
}
