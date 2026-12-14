package com.kanban.client.view;

import com.kanban.client.api.TenantApiClient;
import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.UpdateWorkspaceRequest;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.Role;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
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
import java.util.List;
import java.util.function.Consumer;

/**
 * Dialog managing workspace settings, archive/restore lifecycle, and workspace member roles.
 */
public class WorkspaceSettingsDialog extends JDialog {

    private final TenantApiClient tenantApiClient;
    private final String accessToken;
    private WorkspaceDto workspace;
    private final Runnable onWorkspaceUpdated;
    private final Consumer<String> onInfo;
    private final Consumer<String> onError;

    private final JTextField nameField = new JTextField(22);
    private final JTextArea descriptionArea = new JTextArea(4, 22);
    private final JButton saveButton = new JButton("Save Workspace");
    private final JButton archiveToggleButton = new JButton();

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

    public WorkspaceSettingsDialog(
            Frame owner,
            TenantApiClient tenantApiClient,
            String accessToken,
            WorkspaceDto workspace,
            Runnable onWorkspaceUpdated,
            Consumer<String> onInfo,
            Consumer<String> onError
    ) {
        super(owner, workspace.name() + " — Workspace Settings", true);
        this.tenantApiClient = tenantApiClient;
        this.accessToken = accessToken;
        this.workspace = workspace;
        this.onWorkspaceUpdated = onWorkspaceUpdated;
        this.onInfo = onInfo;
        this.onError = onError;

        setSize(680, 420);
        setLocationRelativeTo(owner);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("General", buildGeneralTab());
        tabs.addTab("Workspace Members", buildMembersTab());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());
        footer.add(closeBtn);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(tabs, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        applyWorkspace();
        loadMembers();
    }

    private void applyWorkspace() {
        nameField.setText(workspace.name());
        descriptionArea.setText(workspace.description() != null ? workspace.description() : "");
        archiveToggleButton.setText(workspace.archived() ? "Restore Workspace" : "Archive Workspace");
    }

    private JPanel buildGeneralTab() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0;
        panel.add(new JLabel("Workspace Name:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1;
        panel.add(nameField, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        panel.add(new JLabel("Description:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1; gbc.weighty = 1;
        gbc.fill = GridBagConstraints.BOTH;
        descriptionArea.setLineWrap(true);
        descriptionArea.setWrapStyleWord(true);
        panel.add(new JScrollPane(descriptionArea), gbc);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.add(archiveToggleButton);
        actions.add(saveButton);
        gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 2; gbc.weighty = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        panel.add(actions, gbc);

        saveButton.addActionListener(e -> saveWorkspace());
        archiveToggleButton.addActionListener(e -> toggleArchive());
        return panel;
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

    private void saveWorkspace() {
        String name = nameField.getText().trim();
        if (name.length() < 2) {
            onError.accept("Workspace name must be at least 2 characters.");
            return;
        }
        UpdateWorkspaceRequest req = new UpdateWorkspaceRequest(
                name, descriptionArea.getText().trim(), workspace.settingsJson(), workspace.version());
        saveButton.setEnabled(false);
        new SwingWorker<WorkspaceDto, Void>() {
            @Override
            protected WorkspaceDto doInBackground() {
                return tenantApiClient.updateWorkspace(accessToken, workspace.id(), req);
            }

            @Override
            protected void done() {
                saveButton.setEnabled(true);
                try {
                    workspace = get();
                    applyWorkspace();
                    onInfo.accept("Updated workspace '" + workspace.name() + "'.");
                    if (onWorkspaceUpdated != null) {
                        onWorkspaceUpdated.run();
                    }
                } catch (Exception ex) {
                    handleError("Failed to update workspace", ex);
                }
            }
        }.execute();
    }

    private void toggleArchive() {
        boolean targetArchived = !workspace.archived();
        archiveToggleButton.setEnabled(false);
        new SwingWorker<WorkspaceDto, Void>() {
            @Override
            protected WorkspaceDto doInBackground() {
                return tenantApiClient.setWorkspaceArchived(accessToken, workspace.id(), targetArchived);
            }

            @Override
            protected void done() {
                archiveToggleButton.setEnabled(true);
                try {
                    workspace = get();
                    applyWorkspace();
                    onInfo.accept(targetArchived ? "Workspace archived." : "Workspace restored.");
                    if (onWorkspaceUpdated != null) {
                        onWorkspaceUpdated.run();
                    }
                } catch (Exception ex) {
                    handleError("Failed to update workspace archive state", ex);
                }
            }
        }.execute();
    }

    private void loadMembers() {
        new SwingWorker<List<MemberDto>, Void>() {
            @Override
            protected List<MemberDto> doInBackground() {
                return tenantApiClient.listWorkspaceMembers(accessToken, workspace.id());
            }

            @Override
            protected void done() {
                try {
                    memberModel.setRowCount(0);
                    for (MemberDto m : get()) {
                        memberModel.addRow(new Object[]{m.userId(), m.username(), m.fullName(), m.role().name()});
                    }
                } catch (Exception ex) {
                    handleError("Failed to load workspace members", ex);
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
                return tenantApiClient.assignWorkspaceMemberRole(
                        accessToken, workspace.id(), new AssignMemberRoleRequest(userId, role));
            }

            @Override
            protected void done() {
                try {
                    MemberDto updated = get();
                    userIdField.setText("");
                    onInfo.accept("Assigned " + updated.role() + " to @" + updated.username());
                    loadMembers();
                } catch (Exception ex) {
                    handleError("Failed to assign workspace role", ex);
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
                tenantApiClient.removeWorkspaceMember(accessToken, workspace.id(), userId);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    loadMembers();
                } catch (Exception ex) {
                    handleError("Failed to remove workspace member", ex);
                }
            }
        }.execute();
    }

    private void handleError(String prefix, Exception ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        onError.accept(prefix + ": " + cause.getMessage());
    }
}
