package com.kanban.client.view;

import com.kanban.client.api.CollaborationApiClient;
import com.kanban.common.dto.AutomationExecutionDto;
import com.kanban.common.dto.AutomationRuleDto;
import com.kanban.common.dto.CreateAutomationRuleRequest;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.enums.AutomationTriggerType;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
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
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.util.function.Consumer;

/**
 * Dialog managing project automation rules, toggles, and execution audit history.
 */
public class AutomationDialog extends JDialog {

    private final CollaborationApiClient collaborationApiClient;
    private final String accessToken;
    private final ProjectDto project;
    private final Consumer<String> onError;

    private final DefaultListModel<AutomationRuleDto> ruleModel = new DefaultListModel<>();
    private final JList<AutomationRuleDto> ruleList = new JList<>(ruleModel);
    private final DefaultListModel<String> execModel = new DefaultListModel<>();
    private final JLabel ruleDetailLabel = new JLabel("Select a rule to inspect conditions & actions.");

    private final JComboBox<String> presetCombo = new JComboBox<>(new String[]{
            "(Custom JSON)",
            "Critical Bug -> Notify Assignees",
            "Moved to DONE -> Notify Assignees",
            "Code Review -> Escalate to HIGH Priority",
            "Priority CRITICAL -> Notify Team"
    });
    private final JTextField nameField = new JTextField(18);
    private final JComboBox<AutomationTriggerType> triggerCombo = new JComboBox<>(AutomationTriggerType.values());
    private final JTextField conditionsField = new JTextField("{\"priority\":\"CRITICAL\"}", 18);
    private final JTextField actionsField = new JTextField("{\"setPriority\":\"HIGH\"}", 18);
    private final JCheckBox enabledCheck = new JCheckBox("Enabled", true);
    private final JButton createRuleButton = new JButton("Create Rule");
    private final JButton toggleRuleButton = new JButton("Enable / Disable");
    private final ObjectMapper jsonMapper = JsonMapper.builder().build();

    public AutomationDialog(
            Frame owner,
            CollaborationApiClient collaborationApiClient,
            String accessToken,
            ProjectDto project,
            Consumer<String> onError
    ) {
        super(owner, "[" + project.projectKey() + "] Project Automations", true);
        this.collaborationApiClient = collaborationApiClient;
        this.accessToken = accessToken;
        this.project = project;
        this.onError = onError;

        setSize(760, 500);
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        ruleList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof AutomationRuleDto r) {
                    setText((r.enabled() ? "[ON] " : "[OFF] ") + r.name() + " (" + r.triggerType() + ")");
                }
                return this;
            }
        });

        JPanel rulesPanel = new JPanel(new BorderLayout(4, 4));
        JLabel rulesLabel = new JLabel("Configured Rules");
        rulesLabel.setFont(rulesLabel.getFont().deriveFont(Font.BOLD));
        rulesPanel.add(rulesLabel, BorderLayout.NORTH);
        rulesPanel.add(new JScrollPane(ruleList), BorderLayout.CENTER);
        JPanel ruleBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        ruleBtns.add(toggleRuleButton);
        rulesPanel.add(ruleBtns, BorderLayout.SOUTH);

        JPanel execPanel = new JPanel(new BorderLayout(4, 4));
        JPanel execHeader = new JPanel(new BorderLayout(2, 2));
        JLabel execLabel = new JLabel("Execution History (Selected Rule)");
        execLabel.setFont(execLabel.getFont().deriveFont(Font.BOLD));
        ruleDetailLabel.setFont(ruleDetailLabel.getFont().deriveFont(11f));
        execHeader.add(execLabel, BorderLayout.NORTH);
        execHeader.add(ruleDetailLabel, BorderLayout.SOUTH);
        execPanel.add(execHeader, BorderLayout.NORTH);
        execPanel.add(new JScrollPane(new JList<>(execModel)), BorderLayout.CENTER);

        JSplitPane centerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, rulesPanel, execPanel);
        centerSplit.setResizeWeight(0.5);

        root.add(buildCreateForm(), BorderLayout.NORTH);
        root.add(centerSplit, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());
        footer.add(closeBtn);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
        wireActions();
        loadRules();
    }

    private JPanel buildCreateForm() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("New Automation Rule"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0;
        form.add(new JLabel("Preset:"), gbc);
        gbc.gridx = 1; gbc.gridwidth = 3; gbc.weightx = 1;
        form.add(presetCombo, gbc);
        gbc.gridwidth = 1;

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
        form.add(new JLabel("Name:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1;
        form.add(nameField, gbc);

        gbc.gridx = 2; gbc.weightx = 0;
        form.add(new JLabel("Trigger:"), gbc);
        gbc.gridx = 3; gbc.weightx = 1;
        form.add(triggerCombo, gbc);

        gbc.gridx = 0; gbc.gridy = 2; gbc.weightx = 0;
        form.add(new JLabel("Conditions JSON:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1;
        conditionsField.setToolTipText("Keys: statusCode, priority, taskType");
        form.add(conditionsField, gbc);

        gbc.gridx = 2; gbc.weightx = 0;
        form.add(new JLabel("Actions JSON:"), gbc);
        gbc.gridx = 3; gbc.weightx = 1;
        actionsField.setToolTipText("Keys: setPriority, addLabelId, assignUserId, notifyMessage");
        form.add(actionsField, gbc);

        JPanel submitRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        submitRow.add(enabledCheck);
        submitRow.add(createRuleButton);
        gbc.gridx = 0; gbc.gridy = 3; gbc.gridwidth = 4;
        form.add(submitRow, gbc);
        return form;
    }

    private void wireActions() {
        presetCombo.addActionListener(e -> applyPreset());
        createRuleButton.addActionListener(e -> createRule());
        toggleRuleButton.addActionListener(e -> toggleSelectedRule());
        ruleList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                AutomationRuleDto selected = ruleList.getSelectedValue();
                if (selected != null) {
                    ruleDetailLabel.setText("IF " + selected.conditionsJson() + " THEN " + selected.actionsJson());
                    loadExecutions(selected.id());
                } else {
                    ruleDetailLabel.setText("Select a rule to inspect conditions & actions.");
                    execModel.clear();
                }
            }
        });
    }

    private void applyPreset() {
        switch (presetCombo.getSelectedIndex()) {
            case 1 -> {
                nameField.setText("Notify on Critical Bug");
                triggerCombo.setSelectedItem(AutomationTriggerType.TASK_CREATED);
                conditionsField.setText("{\"priority\":\"CRITICAL\",\"taskType\":\"BUG\"}");
                actionsField.setText("{\"notifyMessage\":\"Critical bug triage required\"}");
            }
            case 2 -> {
                nameField.setText("Notify on Completion");
                triggerCombo.setSelectedItem(AutomationTriggerType.TASK_MOVED);
                conditionsField.setText("{\"statusCode\":\"DONE\"}");
                actionsField.setText("{\"notifyMessage\":\"Task moved to DONE\"}");
            }
            case 3 -> {
                nameField.setText("Escalate Code Review Priority");
                triggerCombo.setSelectedItem(AutomationTriggerType.TASK_MOVED);
                conditionsField.setText("{\"statusCode\":\"CODE_REVIEW\"}");
                actionsField.setText("{\"setPriority\":\"HIGH\"}");
            }
            case 4 -> {
                nameField.setText("Alert on CRITICAL Escalation");
                triggerCombo.setSelectedItem(AutomationTriggerType.PRIORITY_CHANGED);
                conditionsField.setText("{\"priority\":\"CRITICAL\"}");
                actionsField.setText("{\"notifyMessage\":\"Priority escalated to CRITICAL\"}");
            }
            default -> {
                // Keep manual inputs
            }
        }
    }

    private void loadRules() {
        new SwingWorker<List<AutomationRuleDto>, Void>() {
            @Override
            protected List<AutomationRuleDto> doInBackground() {
                return collaborationApiClient.listAutomationRules(accessToken, project.id());
            }

            @Override
            protected void done() {
                try {
                    ruleModel.clear();
                    for (AutomationRuleDto rule : get()) {
                        ruleModel.addElement(rule);
                    }
                } catch (Exception ex) {
                    handleError("Failed to load automation rules", ex);
                }
            }
        }.execute();
    }

    private void loadExecutions(Long ruleId) {
        new SwingWorker<List<AutomationExecutionDto>, Void>() {
            @Override
            protected List<AutomationExecutionDto> doInBackground() {
                return collaborationApiClient.listAutomationExecutions(accessToken, ruleId);
            }

            @Override
            protected void done() {
                try {
                    execModel.clear();
                    for (AutomationExecutionDto exec : get()) {
                        String err = exec.errorMessage() != null ? " — " + exec.errorMessage() : "";
                        execModel.addElement(exec.status() + " | Task #" + exec.taskId() + " | " + exec.executedAt() + err);
                    }
                } catch (Exception ex) {
                    handleError("Failed to load rule executions", ex);
                }
            }
        }.execute();
    }

    private void createRule() {
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.length() < 2) {
            onError.accept("Rule name must be at least 2 characters.");
            return;
        }
        String conditions = conditionsField.getText() == null ? "" : conditionsField.getText().trim();
        String actions = actionsField.getText() == null ? "" : actionsField.getText().trim();
        try {
            jsonMapper.readTree(conditions);
            jsonMapper.readTree(actions);
        } catch (Exception ex) {
            onError.accept("Conditions and Actions must be valid JSON: " + ex.getMessage());
            return;
        }
        CreateAutomationRuleRequest req = new CreateAutomationRuleRequest(
                name,
                (AutomationTriggerType) triggerCombo.getSelectedItem(),
                "{}",
                conditions,
                actions,
                enabledCheck.isSelected()
        );
        createRuleButton.setEnabled(false);
        new SwingWorker<AutomationRuleDto, Void>() {
            @Override
            protected AutomationRuleDto doInBackground() {
                return collaborationApiClient.createAutomationRule(accessToken, project.id(), req);
            }

            @Override
            protected void done() {
                createRuleButton.setEnabled(true);
                try {
                    get();
                    nameField.setText("");
                    loadRules();
                } catch (Exception ex) {
                    handleError("Failed to create automation rule", ex);
                }
            }
        }.execute();
    }

    private void toggleSelectedRule() {
        AutomationRuleDto selected = ruleList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select an automation rule first.");
            return;
        }
        toggleRuleButton.setEnabled(false);
        new SwingWorker<AutomationRuleDto, Void>() {
            @Override
            protected AutomationRuleDto doInBackground() {
                return collaborationApiClient.toggleAutomationRule(accessToken, selected.id(), !selected.enabled());
            }

            @Override
            protected void done() {
                toggleRuleButton.setEnabled(true);
                try {
                    get();
                    loadRules();
                } catch (Exception ex) {
                    handleError("Failed to toggle rule", ex);
                }
            }
        }.execute();
    }

    private void handleError(String prefix, Exception ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        onError.accept(prefix + ": " + cause.getMessage());
    }
}
