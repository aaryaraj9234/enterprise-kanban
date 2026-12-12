package com.kanban.client.view;

import com.kanban.client.api.CollaborationApiClient;
import com.kanban.client.api.TaskApiClient;
import com.kanban.common.dto.CommentDto;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.CreateDependencyRequest;
import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.TimeEntryDto;
import com.kanban.common.dto.UpdateTaskRequest;
import com.kanban.common.enums.DependencyType;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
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
    private final String accessToken;
    private final Runnable onTaskChanged;
    private final Consumer<String> onError;

    private TaskDto task;

    private final JLabel headerLabel = new JLabel();
    private final JTextField titleField = new JTextField(28);
    private final JTextArea descriptionArea = new JTextArea(5, 28);
    private final JComboBox<TaskPriority> priorityCombo = new JComboBox<>(TaskPriority.values());
    private final JComboBox<TaskType> typeCombo = new JComboBox<>(TaskType.values());
    private final JTextField startDateField = new JTextField(12);
    private final JTextField dueDateField = new JTextField(12);
    private final JTextField estHoursField = new JTextField(8);
    private final JButton saveDetailsButton = new JButton("Save Changes");

    private final DefaultListModel<String> commentListModel = new DefaultListModel<>();
    private final JTextArea newCommentArea = new JTextArea(3, 30);
    private final JButton postCommentButton = new JButton("Post Comment");

    private final DefaultListModel<TaskDependencyDto> depListModel = new DefaultListModel<>();
    private final JList<TaskDependencyDto> depList = new JList<>(depListModel);
    private final JTextField predecessorIdField = new JTextField(8);
    private final JComboBox<DependencyType> depTypeCombo = new JComboBox<>(DependencyType.values());
    private final JButton addDepButton = new JButton("Add Predecessor");
    private final JButton removeDepButton = new JButton("Remove Selected");

    private final DefaultListModel<String> timeListModel = new DefaultListModel<>();
    private final JButton startTimerButton = new JButton("Start Timer");
    private final JButton stopTimerButton = new JButton("Stop Timer");
    private final JTextField manualMinutesField = new JTextField("30", 6);
    private final JTextField manualNoteField = new JTextField(18);
    private final JButton logManualButton = new JButton("Log Manual");

    public TaskDetailDialog(
            Frame owner,
            TaskApiClient taskApiClient,
            CollaborationApiClient collaborationApiClient,
            String accessToken,
            TaskDto task,
            Runnable onTaskChanged,
            Consumer<String> onError
    ) {
        super(owner, task.taskKey() + " — Task Workspace", true);
        this.taskApiClient = taskApiClient;
        this.collaborationApiClient = collaborationApiClient;
        this.accessToken = accessToken;
        this.task = task;
        this.onTaskChanged = onTaskChanged;
        this.onError = onError;

        setSize(720, 520);
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        headerLabel.setFont(headerLabel.getFont().deriveFont(Font.BOLD, 14f));
        refreshHeader();

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Details", buildDetailsTab());
        tabs.addTab("Comments", buildCommentsTab());
        tabs.addTab("Dependencies", buildDependenciesTab());
        tabs.addTab("Time Tracking", buildTimeTrackingTab());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton closeButton = new JButton("Close");
        closeButton.addActionListener(e -> dispose());
        footer.add(closeButton);

        root.add(headerLabel, BorderLayout.NORTH);
        root.add(tabs, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        populateDetailFields();
        loadComments();
        loadDependencies();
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

        JList<String> list = new JList<>(commentListModel);
        JPanel compose = new JPanel(new BorderLayout(6, 6));
        newCommentArea.setLineWrap(true);
        newCommentArea.setWrapStyleWord(true);
        compose.add(new JScrollPane(newCommentArea), BorderLayout.CENTER);
        compose.add(postCommentButton, BorderLayout.EAST);

        panel.add(new JScrollPane(list), BorderLayout.CENTER);
        panel.add(compose, BorderLayout.SOUTH);

        postCommentButton.addActionListener(e -> postComment());
        return panel;
    }

    private JPanel buildDependenciesTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel form = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        form.add(new JLabel("Predecessor Task ID:"));
        form.add(predecessorIdField);
        form.add(depTypeCombo);
        form.add(addDepButton);
        form.add(removeDepButton);

        panel.add(new JScrollPane(depList), BorderLayout.CENTER);
        panel.add(form, BorderLayout.SOUTH);

        addDepButton.addActionListener(e -> addDependency());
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

        UpdateTaskRequest req = new UpdateTaskRequest(
                title,
                descriptionArea.getText(),
                (TaskType) typeCombo.getSelectedItem(),
                (TaskPriority) priorityCombo.getSelectedItem(),
                start,
                due,
                estHours,
                task.recurrenceCron(),
                task.customFieldsJson(),
                task.assigneeIds(),
                task.watcherIds(),
                null,
                task.version()
        );
        saveDetailsButton.setEnabled(false);
        new SwingWorker<TaskDto, Void>() {
            @Override
            protected TaskDto doInBackground() {
                return taskApiClient.updateTask(accessToken, task.id(), req);
            }

            @Override
            protected void done() {
                saveDetailsButton.setEnabled(true);
                try {
                    task = get();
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
                        commentListModel.addElement(c.authorFullName() + " (@" + c.authorUsername() + "): " + c.body());
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to load comments", ex);
                }
            }
        }.execute();
    }

    private void postComment() {
        String body = newCommentArea.getText() == null ? "" : newCommentArea.getText().trim();
        if (body.isEmpty()) {
            onError.accept("Enter a comment before posting.");
            return;
        }
        postCommentButton.setEnabled(false);
        new SwingWorker<CommentDto, Void>() {
            @Override
            protected CommentDto doInBackground() {
                return collaborationApiClient.addComment(accessToken, task.id(), new CreateCommentRequest(null, body));
            }

            @Override
            protected void done() {
                postCommentButton.setEnabled(true);
                try {
                    get();
                    newCommentArea.setText("");
                    loadComments();
                } catch (Exception ex) {
                    handleWorkerError("Failed to post comment", ex);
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
        logManualButton.setEnabled(false);
        new SwingWorker<TimeEntryDto, Void>() {
            @Override
            protected TimeEntryDto doInBackground() {
                return collaborationApiClient.logManualTime(
                        accessToken, task.id(), new ManualTimeEntryRequest(Instant.now(), minutes, note));
            }

            @Override
            protected void done() {
                logManualButton.setEnabled(true);
                try {
                    get();
                    manualNoteField.setText("");
                    loadTimeEntries();
                    if (onTaskChanged != null) {
                        onTaskChanged.run();
                    }
                } catch (Exception ex) {
                    handleWorkerError("Failed to log manual time", ex);
                }
            }
        }.execute();
    }

    private void handleWorkerError(String prefix, Exception ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        onError.accept(prefix + ": " + cause.getMessage());
    }
}
