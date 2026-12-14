package com.kanban.client.view;

import com.kanban.client.api.SearchAndExportApiClient;
import com.kanban.client.api.TenantApiClient;
import com.kanban.common.dto.ActivityLogDto;
import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.UpdateProjectRequest;
import com.kanban.common.enums.Role;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;

/**
 * Dialog managing project metadata/schedule/progress, project member RBAC roles, and project activity history.
 */
public class ProjectSettingsDialog extends JDialog {

    private final TenantApiClient tenantApiClient;
    private final SearchAndExportApiClient searchAndExportApiClient;
    private final String accessToken;
    private ProjectDto project;
    private final Runnable onProjectUpdated;
    private final Consumer<String> onInfo;
    private final Consumer<String> onError;

    private final JButton exportBackupButton = new JButton("Export JSON Backup");

    private final JTextField nameField = new JTextField(24);
    private final JTextField goalField = new JTextField(24);
    private final JTextField startDateField = new JTextField(12);
    private final JTextField dueDateField = new JTextField(12);
    private final JTextField progressField = new JTextField(6);
    private final JCheckBox templateCheck = new JCheckBox("Project Template");
    private final JTextArea descriptionArea = new JTextArea(4, 24);
    private final JButton saveGeneralButton = new JButton("Save Project");

    private final DefaultTableModel memberModel = new DefaultTableModel(
            new String[]{"User ID", "Username", "Full Name", "Role"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable memberTable = new JTable(memberModel);
    private final JTextField userIdField = new JTextField(6);
    private final JComboBox<Role> roleCombo = new JComboBox<>(Role.values());
    private final JButton assignRoleButton = new JButton("Assign Role");
    private final JButton removeMemberButton = new JButton("Remove Selected");

    private final DefaultListModel<String> activityModel = new DefaultListModel<>();

    public ProjectSettingsDialog(
            Frame owner,
            TenantApiClient tenantApiClient,
            SearchAndExportApiClient searchAndExportApiClient,
            String accessToken,
            ProjectDto project,
            Runnable onProjectUpdated,
            Consumer<String> onInfo,
            Consumer<String> onError
    ) {
        super(owner, "[" + project.projectKey() + "] Project Settings", true);
        this.tenantApiClient = tenantApiClient;
        this.searchAndExportApiClient = searchAndExportApiClient;
        this.accessToken = accessToken;
        this.project = project;
        this.onProjectUpdated = onProjectUpdated;
        this.onInfo = onInfo;
        this.onError = onError;

        setSize(760, 480);
        setLocationRelativeTo(owner);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("General & Schedule", buildGeneralTab());
        tabs.addTab("Project Members", buildMembersTab());
        tabs.addTab("Project Activity", buildActivityTab());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        exportBackupButton.setEnabled(searchAndExportApiClient != null);
        exportBackupButton.addActionListener(e -> exportJsonBackup());
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());
        footer.add(exportBackupButton);
        footer.add(closeBtn);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(tabs, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        populateGeneralFields();
        loadMembers();
        loadActivity();
    }

    private void exportJsonBackup() {
        if (searchAndExportApiClient == null) {
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(project.projectKey().toLowerCase() + "-backup.json"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File targetFile = chooser.getSelectedFile();
        exportBackupButton.setEnabled(false);
        new SwingWorker<byte[], Void>() {
            @Override
            protected byte[] doInBackground() {
                return searchAndExportApiClient.exportJson(accessToken, project.id());
            }

            @Override
            protected void done() {
                exportBackupButton.setEnabled(true);
                try {
                    Files.write(targetFile.toPath(), get());
                    onInfo.accept("Exported project JSON backup to " + targetFile.getName());
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to export JSON backup: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void populateGeneralFields() {
        nameField.setText(project.name());
        goalField.setText(project.goal() != null ? project.goal() : "");
        startDateField.setText(project.startDate() != null ? project.startDate().toString() : "");
        dueDateField.setText(project.dueDate() != null ? project.dueDate().toString() : "");
        progressField.setText(project.progressPercent() != null ? project.progressPercent().toPlainString() : "0");
        templateCheck.setSelected(project.template());
        descriptionArea.setText(project.description() != null ? project.description() : "");
    }

    private JPanel buildGeneralTab() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;
        addField(panel, gbc, row++, "Project Name:", nameField);
        addField(panel, gbc, row++, "Goal:", goalField);
        addField(panel, gbc, row++, "Start Date (YYYY-MM-DD):", startDateField);
        addField(panel, gbc, row++, "Due Date (YYYY-MM-DD):", dueDateField);
        addField(panel, gbc, row++, "Progress %:", progressField);
        addField(panel, gbc, row++, "", templateCheck);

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
        panel.add(saveGeneralButton, gbc);

        saveGeneralButton.addActionListener(e -> saveGeneralSettings());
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

    private JPanel buildMembersTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        memberTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.add(new JLabel("User ID:"));
        controls.add(userIdField);
        controls.add(new JLabel("Role:"));
        controls.add(roleCombo);
        controls.add(assignRoleButton);
        controls.add(removeMemberButton);
        panel.add(new JScrollPane(memberTable), BorderLayout.CENTER);
        panel.add(controls, BorderLayout.SOUTH);

        assignRoleButton.addActionListener(e -> assignMemberRole());
        removeMemberButton.addActionListener(e -> removeSelectedMember());
        return panel;
    }

    private JPanel buildActivityTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        JButton refreshBtn = new JButton("Refresh Activity");
        refreshBtn.addActionListener(e -> loadActivity());
        JPanel top = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        top.add(refreshBtn);
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(new JList<>(activityModel)), BorderLayout.CENTER);
        return panel;
    }

    private void saveGeneralSettings() {
        String name = nameField.getText().trim();
        if (name.length() < 2) {
            onError.accept("Project name must be at least 2 characters.");
            return;
        }
        LocalDate start;
        LocalDate due;
        BigDecimal progress;
        try {
            start = startDateField.getText().isBlank() ? null : LocalDate.parse(startDateField.getText().trim());
            due = dueDateField.getText().isBlank() ? null : LocalDate.parse(dueDateField.getText().trim());
            progress = progressField.getText().isBlank()
                    ? BigDecimal.ZERO
                    : new BigDecimal(progressField.getText().trim());
        } catch (Exception ex) {
            onError.accept("Invalid date (YYYY-MM-DD) or progress percentage.");
            return;
        }

        UpdateProjectRequest req = new UpdateProjectRequest(
                name,
                descriptionArea.getText(),
                goalField.getText().trim(),
                project.managerId(),
                start,
                due,
                progress,
                templateCheck.isSelected(),
                project.version()
        );
        saveGeneralButton.setEnabled(false);
        new SwingWorker<ProjectDto, Void>() {
            @Override
            protected ProjectDto doInBackground() {
                return tenantApiClient.updateProject(accessToken, project.id(), req);
            }

            @Override
            protected void done() {
                saveGeneralButton.setEnabled(true);
                try {
                    project = get();
                    populateGeneralFields();
                    onInfo.accept("Updated project '" + project.name() + "'.");
                    if (onProjectUpdated != null) {
                        onProjectUpdated.run();
                    }
                } catch (Exception ex) {
                    handleError("Failed to update project", ex);
                }
            }
        }.execute();
    }

    private void loadMembers() {
        new SwingWorker<List<MemberDto>, Void>() {
            @Override
            protected List<MemberDto> doInBackground() {
                return tenantApiClient.listProjectMembers(accessToken, project.id());
            }

            @Override
            protected void done() {
                try {
                    memberModel.setRowCount(0);
                    for (MemberDto m : get()) {
                        memberModel.addRow(new Object[]{m.userId(), m.username(), m.fullName(), m.role().name()});
                    }
                } catch (Exception ex) {
                    handleError("Failed to load project members", ex);
                }
            }
        }.execute();
    }

    private void assignMemberRole() {
        long userId;
        try {
            userId = Long.parseLong(userIdField.getText().trim());
        } catch (NumberFormatException ex) {
            onError.accept("Enter a numeric User ID.");
            return;
        }
        Role role = (Role) roleCombo.getSelectedItem();
        new SwingWorker<MemberDto, Void>() {
            @Override
            protected MemberDto doInBackground() {
                return tenantApiClient.assignProjectMemberRole(
                        accessToken, project.id(), new AssignMemberRoleRequest(userId, role));
            }

            @Override
            protected void done() {
                try {
                    MemberDto updated = get();
                    userIdField.setText("");
                    onInfo.accept("Assigned " + updated.role() + " to @" + updated.username());
                    loadMembers();
                } catch (Exception ex) {
                    handleError("Failed to assign project role", ex);
                }
            }
        }.execute();
    }

    private void removeSelectedMember() {
        int row = memberTable.getSelectedRow();
        if (row < 0) {
            onError.accept("Select a member row first.");
            return;
        }
        Long userId = (Long) memberModel.getValueAt(row, 0);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                tenantApiClient.removeProjectMember(accessToken, project.id(), userId);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    loadMembers();
                } catch (Exception ex) {
                    handleError("Failed to remove project member", ex);
                }
            }
        }.execute();
    }

    private void loadActivity() {
        new SwingWorker<List<ActivityLogDto>, Void>() {
            @Override
            protected List<ActivityLogDto> doInBackground() {
                return tenantApiClient.listProjectActivity(accessToken, project.id(), 0, 50);
            }

            @Override
            protected void done() {
                try {
                    activityModel.clear();
                    for (ActivityLogDto log : get()) {
                        activityModel.addElement(log.createdAt() + " | @" + log.actorUsername()
                                + " | " + log.action() + " (" + log.entityType() + " #" + log.entityId() + ")");
                    }
                } catch (Exception ex) {
                    handleError("Failed to load project activity", ex);
                }
            }
        }.execute();
    }

    private void handleError(String prefix, Exception ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        onError.accept(prefix + ": " + cause.getMessage());
    }
}
