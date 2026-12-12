package com.kanban.client.view;

import com.kanban.client.api.TenantApiClient;
import com.kanban.common.dto.ActivityLogDto;
import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.CreateInvitationRequest;
import com.kanban.common.dto.CreateTeamRequest;
import com.kanban.common.dto.InvitationDto;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.TeamDto;
import com.kanban.common.enums.Role;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Organization governance dialog managing members/RBAC roles, teams, tokenized invitations, and activity audit logs.
 */
public class OrganizationAdminDialog extends JDialog {

    private final TenantApiClient tenantApiClient;
    private final String accessToken;
    private final OrganizationDto org;
    private final Consumer<String> onInfo;
    private final Consumer<String> onError;

    private final DefaultTableModel memberModel = new DefaultTableModel(
            new String[]{"User ID", "Username", "Full Name", "Email", "Role"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable memberTable = new JTable(memberModel);
    private final JTextField memberUserIdField = new JTextField(6);
    private final JComboBox<Role> memberRoleCombo = new JComboBox<>(Role.values());
    private final JButton assignRoleButton = new JButton("Assign Role");
    private final JButton removeMemberButton = new JButton("Remove Selected");

    private final DefaultListModel<TeamDto> teamModel = new DefaultListModel<>();
    private final JList<TeamDto> teamList = new JList<>(teamModel);
    private final JTextField teamNameField = new JTextField(14);
    private final JTextField teamMemberUserIdField = new JTextField(6);
    private final JButton createTeamButton = new JButton("Create Team");
    private final JButton addTeamMemberButton = new JButton("+ Member ID");
    private final JButton removeTeamMemberButton = new JButton("- Member ID");

    private final DefaultTableModel inviteModel = new DefaultTableModel(
            new String[]{"ID", "Email", "Role", "Status", "Expires", "Token"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable inviteTable = new JTable(inviteModel);
    private final JTextField inviteEmailField = new JTextField(16);
    private final JComboBox<Role> inviteRoleCombo = new JComboBox<>(Role.values());
    private final JButton createInviteButton = new JButton("Send Invite");
    private final JButton revokeInviteButton = new JButton("Revoke Selected");
    private List<InvitationDto> loadedInvites = List.of();

    private final DefaultListModel<String> activityModel = new DefaultListModel<>();

    public OrganizationAdminDialog(
            Frame owner,
            TenantApiClient tenantApiClient,
            String accessToken,
            OrganizationDto org,
            Consumer<String> onInfo,
            Consumer<String> onError
    ) {
        super(owner, org.name() + " (" + org.slug() + ") — Organization Admin", true);
        this.tenantApiClient = tenantApiClient;
        this.accessToken = accessToken;
        this.org = org;
        this.onInfo = onInfo;
        this.onError = onError;

        setSize(820, 500);
        setLocationRelativeTo(owner);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Members & Roles", buildMembersTab());
        tabs.addTab("Teams", buildTeamsTab());
        tabs.addTab("Invitations", buildInvitationsTab());
        tabs.addTab("Activity Audit", buildActivityTab());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());
        footer.add(closeBtn);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(tabs, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        loadMembers();
        loadTeams();
        loadInvitations();
        loadActivity();
    }

    private JPanel buildMembersTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        memberTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.add(new JLabel("User ID:"));
        controls.add(memberUserIdField);
        controls.add(new JLabel("Role:"));
        controls.add(memberRoleCombo);
        controls.add(assignRoleButton);
        controls.add(removeMemberButton);
        panel.add(new JScrollPane(memberTable), BorderLayout.CENTER);
        panel.add(controls, BorderLayout.SOUTH);

        assignRoleButton.addActionListener(e -> assignRole());
        removeMemberButton.addActionListener(e -> removeSelectedMember());
        return panel;
    }

    private JPanel buildTeamsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        teamList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof TeamDto t) {
                    String members = t.members() == null ? "" : t.members().stream()
                            .map(m -> "@" + m.username() + "(" + m.userId() + ")")
                            .collect(Collectors.joining(", "));
                    setText(t.name() + " [" + (members.isEmpty() ? "empty" : members) + "]");
                }
                return this;
            }
        });
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.add(new JLabel("Team Name:"));
        top.add(teamNameField);
        top.add(createTeamButton);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        bottom.add(new JLabel("Member User ID:"));
        bottom.add(teamMemberUserIdField);
        bottom.add(addTeamMemberButton);
        bottom.add(removeTeamMemberButton);

        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(teamList), BorderLayout.CENTER);
        panel.add(bottom, BorderLayout.SOUTH);

        createTeamButton.addActionListener(e -> createTeam());
        addTeamMemberButton.addActionListener(e -> modifyTeamMember(true));
        removeTeamMemberButton.addActionListener(e -> modifyTeamMember(false));
        return panel;
    }

    private JPanel buildInvitationsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        inviteTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.add(new JLabel("Email:"));
        controls.add(inviteEmailField);
        controls.add(new JLabel("Role:"));
        controls.add(inviteRoleCombo);
        controls.add(createInviteButton);
        controls.add(revokeInviteButton);
        panel.add(new JScrollPane(inviteTable), BorderLayout.CENTER);
        panel.add(controls, BorderLayout.SOUTH);

        createInviteButton.addActionListener(e -> createInvitation());
        revokeInviteButton.addActionListener(e -> revokeSelectedInvitation());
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

    private void loadMembers() {
        new SwingWorker<List<MemberDto>, Void>() {
            @Override
            protected List<MemberDto> doInBackground() {
                return tenantApiClient.listOrgMembers(accessToken, org.id());
            }

            @Override
            protected void done() {
                try {
                    memberModel.setRowCount(0);
                    for (MemberDto m : get()) {
                        memberModel.addRow(new Object[]{m.userId(), m.username(), m.fullName(), m.email(), m.role().name()});
                    }
                } catch (Exception ex) {
                    handleError("Failed to load members", ex);
                }
            }
        }.execute();
    }

    private void assignRole() {
        long userId;
        try {
            userId = Long.parseLong(memberUserIdField.getText().trim());
        } catch (NumberFormatException ex) {
            onError.accept("Enter a numeric User ID.");
            return;
        }
        Role role = (Role) memberRoleCombo.getSelectedItem();
        new SwingWorker<MemberDto, Void>() {
            @Override
            protected MemberDto doInBackground() {
                return tenantApiClient.assignOrgMemberRole(accessToken, org.id(), new AssignMemberRoleRequest(userId, role));
            }

            @Override
            protected void done() {
                try {
                    MemberDto updated = get();
                    onInfo.accept("Assigned " + updated.role() + " to @" + updated.username());
                    loadMembers();
                } catch (Exception ex) {
                    handleError("Failed to assign role", ex);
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
                tenantApiClient.removeOrgMember(accessToken, org.id(), userId);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    loadMembers();
                } catch (Exception ex) {
                    handleError("Failed to remove member", ex);
                }
            }
        }.execute();
    }

    private void loadTeams() {
        new SwingWorker<List<TeamDto>, Void>() {
            @Override
            protected List<TeamDto> doInBackground() {
                return tenantApiClient.listTeams(accessToken, org.id());
            }

            @Override
            protected void done() {
                try {
                    teamModel.clear();
                    for (TeamDto t : get()) {
                        teamModel.addElement(t);
                    }
                } catch (Exception ex) {
                    handleError("Failed to load teams", ex);
                }
            }
        }.execute();
    }

    private void createTeam() {
        String name = teamNameField.getText().trim();
        if (name.length() < 2) {
            onError.accept("Team name must be at least 2 characters.");
            return;
        }
        new SwingWorker<TeamDto, Void>() {
            @Override
            protected TeamDto doInBackground() {
                return tenantApiClient.createTeam(accessToken, org.id(), new CreateTeamRequest(name, null));
            }

            @Override
            protected void done() {
                try {
                    get();
                    teamNameField.setText("");
                    loadTeams();
                } catch (Exception ex) {
                    handleError("Failed to create team", ex);
                }
            }
        }.execute();
    }

    private void modifyTeamMember(boolean add) {
        TeamDto selected = teamList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select a team first.");
            return;
        }
        long userId;
        try {
            userId = Long.parseLong(teamMemberUserIdField.getText().trim());
        } catch (NumberFormatException ex) {
            onError.accept("Enter a numeric Member User ID.");
            return;
        }
        new SwingWorker<TeamDto, Void>() {
            @Override
            protected TeamDto doInBackground() {
                return add
                        ? tenantApiClient.addTeamMember(accessToken, org.id(), selected.id(), userId)
                        : tenantApiClient.removeTeamMember(accessToken, org.id(), selected.id(), userId);
            }

            @Override
            protected void done() {
                try {
                    get();
                    teamMemberUserIdField.setText("");
                    loadTeams();
                } catch (Exception ex) {
                    handleError("Failed to update team membership", ex);
                }
            }
        }.execute();
    }

    private void loadInvitations() {
        new SwingWorker<List<InvitationDto>, Void>() {
            @Override
            protected List<InvitationDto> doInBackground() {
                return tenantApiClient.listInvitations(accessToken, org.id());
            }

            @Override
            protected void done() {
                try {
                    loadedInvites = get();
                    inviteModel.setRowCount(0);
                    for (InvitationDto inv : loadedInvites) {
                        inviteModel.addRow(new Object[]{
                                inv.id(), inv.email(), inv.role().name(), inv.status(),
                                inv.expiresAt(), inv.devInvitationToken() != null ? inv.devInvitationToken() : ""
                        });
                    }
                } catch (Exception ex) {
                    handleError("Failed to load invitations", ex);
                }
            }
        }.execute();
    }

    private void createInvitation() {
        String email = inviteEmailField.getText().trim();
        if (email.isEmpty()) {
            onError.accept("Enter an email address.");
            return;
        }
        Role role = (Role) inviteRoleCombo.getSelectedItem();
        new SwingWorker<InvitationDto, Void>() {
            @Override
            protected InvitationDto doInBackground() {
                return tenantApiClient.createInvitation(
                        accessToken, org.id(), new CreateInvitationRequest(email, role, null, null));
            }

            @Override
            protected void done() {
                try {
                    InvitationDto created = get();
                    inviteEmailField.setText("");
                    onInfo.accept("Invited " + created.email()
                            + (created.devInvitationToken() != null ? " (token: " + created.devInvitationToken() + ")" : ""));
                    loadInvitations();
                } catch (Exception ex) {
                    handleError("Failed to create invitation", ex);
                }
            }
        }.execute();
    }

    private void revokeSelectedInvitation() {
        int row = inviteTable.getSelectedRow();
        if (row < 0 || row >= loadedInvites.size()) {
            onError.accept("Select an invitation row first.");
            return;
        }
        Long invId = loadedInvites.get(row).id();
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                tenantApiClient.revokeInvitation(accessToken, org.id(), invId);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    loadInvitations();
                } catch (Exception ex) {
                    handleError("Failed to revoke invitation", ex);
                }
            }
        }.execute();
    }

    private void loadActivity() {
        new SwingWorker<List<ActivityLogDto>, Void>() {
            @Override
            protected List<ActivityLogDto> doInBackground() {
                return tenantApiClient.listOrgActivity(accessToken, org.id(), 0, 50);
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
                    handleError("Failed to load activity log", ex);
                }
            }
        }.execute();
    }

    private void handleError(String prefix, Exception ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        onError.accept(prefix + ": " + cause.getMessage());
    }
}
