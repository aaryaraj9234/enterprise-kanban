package com.kanban.client.view;

import com.kanban.client.api.BoardApiClient;
import com.kanban.common.dto.CreateWorkflowRequest;
import com.kanban.common.dto.CreateWorkflowStatusRequest;
import com.kanban.common.dto.CreateWorkflowTransitionRequest;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.WorkflowDto;
import com.kanban.common.dto.WorkflowStatusDto;
import com.kanban.common.dto.WorkflowTransitionDto;
import com.kanban.common.enums.WorkflowStatusCategory;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.util.List;
import java.util.function.Consumer;

/**
 * Custom workflow builder dialog managing workflow statuses and allowed state transitions.
 */
public class WorkflowBuilderDialog extends JDialog {

    private final BoardApiClient boardApiClient;
    private final String accessToken;
    private final ProjectDto project;
    private final Consumer<String> onInfo;
    private final Consumer<String> onError;

    private final JComboBox<WorkflowDto> workflowCombo = new JComboBox<>();
    private final JButton newWorkflowButton = new JButton("+ Workflow");
    private final JButton defaultWorkflowButton = new JButton("+ Default Workflow");

    private final DefaultListModel<WorkflowStatusDto> statusModel = new DefaultListModel<>();
    private final JList<WorkflowStatusDto> statusList = new JList<>(statusModel);
    private final JTextField statusCodeField = new JTextField(10);
    private final JTextField statusNameField = new JTextField(12);
    private final JComboBox<WorkflowStatusCategory> categoryCombo = new JComboBox<>(WorkflowStatusCategory.values());
    private final JTextField colorHexField = new JTextField("#3B82F6", 7);
    private final JCheckBox terminalCheck = new JCheckBox("Terminal");
    private final JButton addStatusButton = new JButton("Add Status");
    private final JButton deleteStatusButton = new JButton("Delete Status");

    private final DefaultListModel<WorkflowTransitionDto> transitionModel = new DefaultListModel<>();
    private final JList<WorkflowTransitionDto> transitionList = new JList<>(transitionModel);
    private final JComboBox<WorkflowStatusDto> fromStatusCombo = new JComboBox<>();
    private final JComboBox<WorkflowStatusDto> toStatusCombo = new JComboBox<>();
    private final JCheckBox approvalCheck = new JCheckBox("Requires Approval");
    private final JCheckBox requireAssigneeCheck = new JCheckBox("Require Assignee");
    private final JCheckBox requireDueDateCheck = new JCheckBox("Require Due Date");
    private final JCheckBox requireDescriptionCheck = new JCheckBox("Require Description");
    private final JButton addTransitionButton = new JButton("Add Transition");
    private final JButton deleteTransitionButton = new JButton("Delete Transition");

    public WorkflowBuilderDialog(
            Frame owner,
            BoardApiClient boardApiClient,
            String accessToken,
            ProjectDto project,
            Consumer<String> onInfo,
            Consumer<String> onError
    ) {
        super(owner, "[" + project.projectKey() + "] Workflow Builder", true);
        this.boardApiClient = boardApiClient;
        this.accessToken = accessToken;
        this.project = project;
        this.onInfo = onInfo;
        this.onError = onError;

        setSize(860, 560);
        setLocationRelativeTo(owner);

        configureRenderers();

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        top.add(new JLabel("Workflow:"));
        top.add(workflowCombo);
        top.add(newWorkflowButton);
        top.add(defaultWorkflowButton);

        JSplitPane centerSplit = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                buildStatusesPanel(),
                buildTransitionsPanel()
        );
        centerSplit.setResizeWeight(0.5);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());
        footer.add(closeBtn);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        root.add(top, BorderLayout.NORTH);
        root.add(centerSplit, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        wireActions();
        loadWorkflows(null);
    }

    private void configureRenderers() {
        workflowCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof WorkflowDto wf) {
                    setText(wf.name() + " (" + wf.statuses().size() + " statuses)");
                }
                return this;
            }
        });
        DefaultListCellRenderer statusRenderer = new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof WorkflowStatusDto s) {
                    setText(s.name() + " [" + s.code() + ", " + s.category() + (s.terminal() ? ", TERMINAL" : "") + "]");
                }
                return this;
            }
        };
        statusList.setCellRenderer(statusRenderer);
        fromStatusCombo.setRenderer(statusRenderer);
        toStatusCombo.setRenderer(statusRenderer);

        transitionList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof WorkflowTransitionDto t) {
                    StringBuilder sb = new StringBuilder();
                    sb.append(t.fromStatusCode()).append(" -> ").append(t.toStatusCode());
                    if (t.requiresApproval()) {
                        sb.append(" [APPROVAL]");
                    }
                    if (t.conditionExpr() != null && !t.conditionExpr().isBlank()) {
                        sb.append(" [").append(t.conditionExpr()).append("]");
                    }
                    setText(sb.toString());
                }
                return this;
            }
        });
    }

    private JPanel buildStatusesPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        JLabel title = new JLabel("Statuses");
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        panel.add(title, BorderLayout.NORTH);
        panel.add(new JScrollPane(statusList), BorderLayout.CENTER);

        JPanel form = new JPanel(new BorderLayout(4, 4));
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row1.add(new JLabel("Code:"));
        row1.add(statusCodeField);
        row1.add(new JLabel("Name:"));
        row1.add(statusNameField);
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row2.add(categoryCombo);
        row2.add(colorHexField);
        row2.add(terminalCheck);
        JPanel row3 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row3.add(addStatusButton);
        row3.add(deleteStatusButton);

        form.add(row1, BorderLayout.NORTH);
        form.add(row2, BorderLayout.CENTER);
        form.add(row3, BorderLayout.SOUTH);
        panel.add(form, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildTransitionsPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        JLabel title = new JLabel("Allowed Transitions");
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        panel.add(title, BorderLayout.NORTH);
        panel.add(new JScrollPane(transitionList), BorderLayout.CENTER);

        JPanel form = new JPanel(new BorderLayout(4, 4));
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row1.add(new JLabel("From:"));
        row1.add(fromStatusCombo);
        row1.add(new JLabel("To:"));
        row1.add(toStatusCombo);
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row2.add(requireAssigneeCheck);
        row2.add(requireDueDateCheck);
        row2.add(requireDescriptionCheck);
        JPanel row3 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row3.add(approvalCheck);
        row3.add(addTransitionButton);
        row3.add(deleteTransitionButton);

        form.add(row1, BorderLayout.NORTH);
        form.add(row2, BorderLayout.CENTER);
        form.add(row3, BorderLayout.SOUTH);
        panel.add(form, BorderLayout.SOUTH);
        return panel;
    }

    private void wireActions() {
        workflowCombo.addActionListener(e -> renderSelectedWorkflow());
        newWorkflowButton.addActionListener(e -> promptCreateWorkflow());
        defaultWorkflowButton.addActionListener(e -> createDefaultWorkflow());
        addStatusButton.addActionListener(e -> addStatus());
        deleteStatusButton.addActionListener(e -> deleteSelectedStatus());
        addTransitionButton.addActionListener(e -> addTransition());
        deleteTransitionButton.addActionListener(e -> deleteSelectedTransition());
    }

    private void loadWorkflows(Long preferredId) {
        new SwingWorker<List<WorkflowDto>, Void>() {
            @Override
            protected List<WorkflowDto> doInBackground() {
                return boardApiClient.listWorkflows(accessToken, project.id());
            }

            @Override
            protected void done() {
                try {
                    List<WorkflowDto> workflows = get();
                    workflowCombo.removeAllItems();
                    for (WorkflowDto wf : workflows) {
                        workflowCombo.addItem(wf);
                    }
                    if (preferredId != null) {
                        for (int i = 0; i < workflows.size(); i++) {
                            if (workflows.get(i).id().equals(preferredId)) {
                                workflowCombo.setSelectedIndex(i);
                                break;
                            }
                        }
                    }
                    renderSelectedWorkflow();
                } catch (Exception ex) {
                    handleError("Failed to load workflows", ex);
                }
            }
        }.execute();
    }

    private void renderSelectedWorkflow() {
        statusModel.clear();
        transitionModel.clear();
        fromStatusCombo.removeAllItems();
        toStatusCombo.removeAllItems();

        WorkflowDto wf = (WorkflowDto) workflowCombo.getSelectedItem();
        if (wf == null) {
            return;
        }
        for (WorkflowStatusDto s : wf.statuses()) {
            statusModel.addElement(s);
            fromStatusCombo.addItem(s);
            toStatusCombo.addItem(s);
        }
        for (WorkflowTransitionDto t : wf.transitions()) {
            transitionModel.addElement(t);
        }
    }

    private void promptCreateWorkflow() {
        String name = JOptionPane.showInputDialog(this, "Workflow Name:", "New Custom Workflow", JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) {
            return;
        }
        new SwingWorker<WorkflowDto, Void>() {
            @Override
            protected WorkflowDto doInBackground() {
                return boardApiClient.createWorkflow(
                        accessToken, project.id(), new CreateWorkflowRequest(name.trim(), false));
            }

            @Override
            protected void done() {
                try {
                    WorkflowDto created = get();
                    onInfo.accept("Created workflow '" + created.name() + "'.");
                    loadWorkflows(created.id());
                } catch (Exception ex) {
                    handleError("Failed to create workflow", ex);
                }
            }
        }.execute();
    }

    private void createDefaultWorkflow() {
        new SwingWorker<WorkflowDto, Void>() {
            @Override
            protected WorkflowDto doInBackground() {
                return boardApiClient.createDefaultWorkflow(accessToken, project.id());
            }

            @Override
            protected void done() {
                try {
                    WorkflowDto created = get();
                    onInfo.accept("Created default workflow.");
                    loadWorkflows(created.id());
                } catch (Exception ex) {
                    handleError("Failed to create default workflow", ex);
                }
            }
        }.execute();
    }

    private void addStatus() {
        WorkflowDto wf = (WorkflowDto) workflowCombo.getSelectedItem();
        if (wf == null) {
            onError.accept("Select or create a workflow first.");
            return;
        }
        String code = statusCodeField.getText().trim().toUpperCase();
        String name = statusNameField.getText().trim();
        if (code.length() < 2 || name.isEmpty()) {
            onError.accept("Provide uppercase Status Code and Name.");
            return;
        }
        CreateWorkflowStatusRequest req = new CreateWorkflowStatusRequest(
                code,
                name,
                (WorkflowStatusCategory) categoryCombo.getSelectedItem(),
                colorHexField.getText().trim(),
                wf.statuses().size(),
                terminalCheck.isSelected()
        );
        new SwingWorker<WorkflowStatusDto, Void>() {
            @Override
            protected WorkflowStatusDto doInBackground() {
                return boardApiClient.addWorkflowStatus(accessToken, wf.id(), req);
            }

            @Override
            protected void done() {
                try {
                    get();
                    statusCodeField.setText("");
                    statusNameField.setText("");
                    loadWorkflows(wf.id());
                } catch (Exception ex) {
                    handleError("Failed to add status", ex);
                }
            }
        }.execute();
    }

    private void deleteSelectedStatus() {
        WorkflowDto wf = (WorkflowDto) workflowCombo.getSelectedItem();
        WorkflowStatusDto selected = statusList.getSelectedValue();
        if (wf == null || selected == null) {
            onError.accept("Select a workflow status first.");
            return;
        }
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                boardApiClient.deleteWorkflowStatus(accessToken, wf.id(), selected.id());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    loadWorkflows(wf.id());
                } catch (Exception ex) {
                    handleError("Failed to delete status", ex);
                }
            }
        }.execute();
    }

    private void addTransition() {
        WorkflowDto wf = (WorkflowDto) workflowCombo.getSelectedItem();
        WorkflowStatusDto from = (WorkflowStatusDto) fromStatusCombo.getSelectedItem();
        WorkflowStatusDto to = (WorkflowStatusDto) toStatusCombo.getSelectedItem();
        if (wf == null || from == null || to == null) {
            onError.accept("Select workflow, From status, and To status.");
            return;
        }
        String conditionExpr = buildConditionExpression();
        new SwingWorker<WorkflowTransitionDto, Void>() {
            @Override
            protected WorkflowTransitionDto doInBackground() {
                return boardApiClient.addWorkflowTransition(accessToken, wf.id(),
                        new CreateWorkflowTransitionRequest(
                                from.id(), to.id(), approvalCheck.isSelected(), conditionExpr));
            }

            @Override
            protected void done() {
                try {
                    get();
                    approvalCheck.setSelected(false);
                    requireAssigneeCheck.setSelected(false);
                    requireDueDateCheck.setSelected(false);
                    requireDescriptionCheck.setSelected(false);
                    loadWorkflows(wf.id());
                } catch (Exception ex) {
                    handleError("Failed to add transition", ex);
                }
            }
        }.execute();
    }

    private String buildConditionExpression() {
        List<String> tokens = new java.util.ArrayList<>();
        if (requireAssigneeCheck.isSelected()) {
            tokens.add("REQUIRE_ASSIGNEE");
        }
        if (requireDueDateCheck.isSelected()) {
            tokens.add("REQUIRE_DUE_DATE");
        }
        if (requireDescriptionCheck.isSelected()) {
            tokens.add("REQUIRE_DESCRIPTION");
        }
        return tokens.isEmpty() ? null : String.join(", ", tokens);
    }

    private void deleteSelectedTransition() {
        WorkflowDto wf = (WorkflowDto) workflowCombo.getSelectedItem();
        WorkflowTransitionDto selected = transitionList.getSelectedValue();
        if (wf == null || selected == null) {
            onError.accept("Select a transition first.");
            return;
        }
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                boardApiClient.deleteWorkflowTransition(accessToken, wf.id(), selected.id());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    loadWorkflows(wf.id());
                } catch (Exception ex) {
                    handleError("Failed to delete transition", ex);
                }
            }
        }.execute();
    }

    private void handleError(String prefix, Exception ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        onError.accept(prefix + ": " + cause.getMessage());
    }
}
