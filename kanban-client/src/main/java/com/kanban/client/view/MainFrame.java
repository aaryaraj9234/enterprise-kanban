package com.kanban.client.view;

import com.kanban.client.api.AuthApiClient;
import com.kanban.client.api.BoardApiClient;
import com.kanban.client.api.TaskApiClient;
import com.kanban.client.api.TenantApiClient;
import com.kanban.client.config.ClientConfig;
import com.kanban.client.config.ThemeManager;
import com.kanban.common.dto.AcceptInvitationRequest;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.DuplicateProjectRequest;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RefreshTokenRequest;
import com.kanban.common.dto.WorkspaceDto;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Primary desktop shell frame providing organization/workspace switching and project management.
 */
public class MainFrame extends JFrame {

    private final ClientConfig config;
    private final AuthResponse session;
    private final AuthApiClient authApiClient;
    private final TenantApiClient tenantApiClient;
    private final BoardApiClient boardApiClient;
    private final TaskApiClient taskApiClient;
    private final BoardViewPanel boardViewPanel;

    private final JComboBox<OrganizationDto> orgCombo = new JComboBox<>();
    private final JComboBox<WorkspaceDto> workspaceCombo = new JComboBox<>();
    private final DefaultListModel<ProjectDto> projectListModel = new DefaultListModel<>();
    private final JList<ProjectDto> projectList = new JList<>(projectListModel);
    private final JCheckBox includeArchivedCheck = new JCheckBox("Show Archived");
    private final JLabel statusLabel = new JLabel(" ");

    private final JButton newOrgButton = new JButton("+ Org");
    private final JButton newWorkspaceButton = new JButton("+ Workspace");
    private final JButton newProjectButton = new JButton("+ New Project");
    private final JButton duplicateProjectButton = new JButton("Duplicate");
    private final JButton toggleArchiveButton = new JButton("Archive / Restore");
    private final JButton acceptInviteButton = new JButton("Join via Invite");
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton signOutButton = new JButton("Sign Out");

    private boolean suppressingComboEvents;

    public MainFrame(
            ClientConfig config,
            AuthResponse session,
            AuthApiClient authApiClient,
            TenantApiClient tenantApiClient,
            BoardApiClient boardApiClient,
            TaskApiClient taskApiClient
    ) {
        super("Enterprise Kanban Platform");
        this.config = config;
        this.session = session;
        this.authApiClient = authApiClient;
        this.tenantApiClient = tenantApiClient;
        this.boardApiClient = boardApiClient;
        this.taskApiClient = taskApiClient;
        this.boardViewPanel = new BoardViewPanel(
                boardApiClient,
                taskApiClient,
                session.accessToken(),
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1024, 680));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(12, 12));

        configureRenderers();
        add(buildTopBar(), BorderLayout.NORTH);
        add(buildSidebar(), BorderLayout.WEST);
        add(buildCenterPanel(), BorderLayout.CENTER);
        add(buildStatusBar(), BorderLayout.SOUTH);

        wireActions();
        loadOrganizations(null);
    }

    private void configureRenderers() {
        orgCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof OrganizationDto org) {
                    setText(org.name() + " (" + org.slug() + ")");
                }
                return this;
            }
        });
        workspaceCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof WorkspaceDto ws) {
                    setText(ws.name());
                }
                return this;
            }
        });
        projectList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof ProjectDto p) {
                    String suffix = p.archived() ? " [ARCHIVED]" : (p.template() ? " [TEMPLATE]" : "");
                    setText("[" + p.projectKey() + "] " + p.name() + suffix);
                }
                return this;
            }
        });
        projectList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    }

    private JPanel buildTopBar() {
        JPanel bar = new JPanel(new BorderLayout(12, 8));
        bar.setBorder(BorderFactory.createEmptyBorder(12, 16, 4, 16));

        JLabel userLabel = new JLabel("Signed in: " + session.user().fullName()
                + " (@" + session.user().username() + ", " + session.user().systemRole() + ")");
        userLabel.setFont(userLabel.getFont().deriveFont(Font.BOLD, 13f));

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton themeButton = new JButton("Toggle Theme");
        themeButton.addActionListener(e -> ThemeManager.toggle());

        rightActions.add(acceptInviteButton);
        rightActions.add(refreshButton);
        rightActions.add(themeButton);
        rightActions.add(signOutButton);

        bar.add(userLabel, BorderLayout.WEST);
        bar.add(rightActions, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setPreferredSize(new Dimension(290, 0));
        sidebar.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 8));

        JLabel orgHeader = new JLabel("Organization");
        orgHeader.setFont(orgHeader.getFont().deriveFont(Font.BOLD));
        orgHeader.setAlignmentX(LEFT_ALIGNMENT);

        orgCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        orgCombo.setAlignmentX(LEFT_ALIGNMENT);

        JPanel orgActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
        orgActions.setAlignmentX(LEFT_ALIGNMENT);
        orgActions.add(newOrgButton);

        JLabel wsHeader = new JLabel("Workspace");
        wsHeader.setFont(wsHeader.getFont().deriveFont(Font.BOLD));
        wsHeader.setAlignmentX(LEFT_ALIGNMENT);

        workspaceCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        workspaceCombo.setAlignmentX(LEFT_ALIGNMENT);

        JPanel wsActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
        wsActions.setAlignmentX(LEFT_ALIGNMENT);
        wsActions.add(newWorkspaceButton);

        sidebar.add(orgHeader);
        sidebar.add(Box.createVerticalStrut(4));
        sidebar.add(orgCombo);
        sidebar.add(orgActions);
        sidebar.add(Box.createVerticalStrut(16));
        sidebar.add(wsHeader);
        sidebar.add(Box.createVerticalStrut(4));
        sidebar.add(workspaceCombo);
        sidebar.add(wsActions);
        sidebar.add(Box.createVerticalGlue());
        return sidebar;
    }

    private JPanel buildCenterPanel() {
        JPanel center = new JPanel(new BorderLayout(8, 8));
        center.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 16));

        JPanel header = new JPanel(new BorderLayout());
        JLabel projectsTitle = new JLabel("Workspace Projects");
        projectsTitle.setFont(projectsTitle.getFont().deriveFont(Font.BOLD, 16f));

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        toolbar.add(includeArchivedCheck);
        toolbar.add(newProjectButton);
        toolbar.add(duplicateProjectButton);
        toolbar.add(toggleArchiveButton);

        header.add(projectsTitle, BorderLayout.WEST);
        header.add(toolbar, BorderLayout.EAST);

        JSplitPane splitPane = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(projectList),
                boardViewPanel
        );
        splitPane.setDividerLocation(150);
        splitPane.setResizeWeight(0.25);

        center.add(header, BorderLayout.NORTH);
        center.add(splitPane, BorderLayout.CENTER);
        return center;
    }

    private JPanel buildStatusBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.setBorder(BorderFactory.createEmptyBorder(0, 16, 10, 16));
        bar.add(statusLabel);
        return bar;
    }

    private void wireActions() {
        orgCombo.addActionListener(e -> {
            if (!suppressingComboEvents) {
                OrganizationDto selected = (OrganizationDto) orgCombo.getSelectedItem();
                loadWorkspaces(selected != null ? selected.id() : null, null);
            }
        });
        workspaceCombo.addActionListener(e -> {
            if (!suppressingComboEvents) {
                WorkspaceDto selected = (WorkspaceDto) workspaceCombo.getSelectedItem();
                loadProjects(selected != null ? selected.id() : null);
            }
        });
        includeArchivedCheck.addActionListener(e -> {
            WorkspaceDto selected = (WorkspaceDto) workspaceCombo.getSelectedItem();
            loadProjects(selected != null ? selected.id() : null);
        });
        projectList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                boardViewPanel.setProject(projectList.getSelectedValue());
            }
        });
        refreshButton.addActionListener(e -> {
            OrganizationDto selected = (OrganizationDto) orgCombo.getSelectedItem();
            loadOrganizations(selected != null ? selected.id() : null);
        });
        newOrgButton.addActionListener(e -> promptCreateOrganization());
        newWorkspaceButton.addActionListener(e -> promptCreateWorkspace());
        newProjectButton.addActionListener(e -> promptCreateProject());
        duplicateProjectButton.addActionListener(e -> promptDuplicateProject());
        toggleArchiveButton.addActionListener(e -> toggleArchiveSelectedProject());
        acceptInviteButton.addActionListener(e -> promptAcceptInvitation());
        signOutButton.addActionListener(e -> performLogout());
    }

    private void loadOrganizations(Long preferredOrgId) {
        runAsync(
                "Loading organizations...",
                () -> tenantApiClient.listOrganizations(session.accessToken()),
                orgs -> {
                    suppressingComboEvents = true;
                    orgCombo.setModel(new DefaultComboBoxModel<>(orgs.toArray(OrganizationDto[]::new)));
                    selectMatchingOrg(orgs, preferredOrgId);
                    suppressingComboEvents = false;
                    OrganizationDto active = (OrganizationDto) orgCombo.getSelectedItem();
                    loadWorkspaces(active != null ? active.id() : null, null);
                    showStatus("Loaded " + orgs.size() + " organization(s).", false);
                }
        );
    }

    private void loadWorkspaces(Long orgId, Long preferredWorkspaceId) {
        if (orgId == null) {
            suppressingComboEvents = true;
            workspaceCombo.setModel(new DefaultComboBoxModel<>());
            suppressingComboEvents = false;
            projectListModel.clear();
            return;
        }
        runAsync(
                "Loading workspaces...",
                () -> tenantApiClient.listWorkspaces(session.accessToken(), orgId),
                workspaces -> {
                    suppressingComboEvents = true;
                    workspaceCombo.setModel(new DefaultComboBoxModel<>(workspaces.toArray(WorkspaceDto[]::new)));
                    selectMatchingWorkspace(workspaces, preferredWorkspaceId);
                    suppressingComboEvents = false;
                    WorkspaceDto active = (WorkspaceDto) workspaceCombo.getSelectedItem();
                    loadProjects(active != null ? active.id() : null);
                }
        );
    }

    private void loadProjects(Long workspaceId) {
        projectListModel.clear();
        if (workspaceId == null) {
            boardViewPanel.setProject(null);
            return;
        }
        boolean includeArchived = includeArchivedCheck.isSelected();
        runAsync(
                "Loading projects...",
                () -> tenantApiClient.listProjects(session.accessToken(), workspaceId, includeArchived),
                projects -> {
                    projectListModel.clear();
                    projects.forEach(projectListModel::addElement);
                    if (!projects.isEmpty()) {
                        projectList.setSelectedIndex(0);
                    } else {
                        boardViewPanel.setProject(null);
                    }
                    showStatus("Loaded " + projects.size() + " project(s).", false);
                }
        );
    }

    private void promptCreateOrganization() {
        String name = JOptionPane.showInputDialog(this, "Organization Name:", "New Organization", JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) {
            return;
        }
        runAsync(
                "Creating organization...",
                () -> tenantApiClient.createOrganization(session.accessToken(), new CreateOrganizationRequest(name.trim(), null, null)),
                created -> loadOrganizations(created.id())
        );
    }

    private void promptCreateWorkspace() {
        OrganizationDto org = (OrganizationDto) orgCombo.getSelectedItem();
        if (org == null) {
            showStatus("Select or create an organization first.", true);
            return;
        }
        String name = JOptionPane.showInputDialog(this, "Workspace Name:", "New Workspace", JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) {
            return;
        }
        runAsync(
                "Creating workspace...",
                () -> tenantApiClient.createWorkspace(session.accessToken(), org.id(), new CreateWorkspaceRequest(name.trim(), null, null)),
                created -> loadWorkspaces(org.id(), created.id())
        );
    }

    private void promptCreateProject() {
        WorkspaceDto ws = (WorkspaceDto) workspaceCombo.getSelectedItem();
        if (ws == null) {
            showStatus("Select or create a workspace first.", true);
            return;
        }
        String key = JOptionPane.showInputDialog(this, "Project Key (e.g. KAN):", "New Project", JOptionPane.PLAIN_MESSAGE);
        if (key == null || key.isBlank()) {
            return;
        }
        String name = JOptionPane.showInputDialog(this, "Project Name:", "New Project", JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) {
            return;
        }
        runAsync(
                "Creating project...",
                () -> tenantApiClient.createProject(
                        session.accessToken(),
                        ws.id(),
                        new CreateProjectRequest(key.trim().toUpperCase(), name.trim(), null, null, null, null, null, false)
                ),
                created -> loadProjects(ws.id())
        );
    }

    private void promptDuplicateProject() {
        ProjectDto selected = projectList.getSelectedValue();
        WorkspaceDto ws = (WorkspaceDto) workspaceCombo.getSelectedItem();
        if (selected == null || ws == null) {
            showStatus("Select a project to duplicate.", true);
            return;
        }
        String key = JOptionPane.showInputDialog(this, "New Project Key:", "Duplicate Project", JOptionPane.PLAIN_MESSAGE);
        if (key == null || key.isBlank()) {
            return;
        }
        String name = JOptionPane.showInputDialog(this, "New Project Name:", selected.name() + " Copy");
        if (name == null || name.isBlank()) {
            return;
        }
        runAsync(
                "Duplicating project...",
                () -> tenantApiClient.duplicateProject(
                        session.accessToken(),
                        selected.id(),
                        new DuplicateProjectRequest(key.trim().toUpperCase(), name.trim())
                ),
                created -> loadProjects(ws.id())
        );
    }

    private void toggleArchiveSelectedProject() {
        ProjectDto selected = projectList.getSelectedValue();
        WorkspaceDto ws = (WorkspaceDto) workspaceCombo.getSelectedItem();
        if (selected == null || ws == null) {
            showStatus("Select a project first.", true);
            return;
        }
        boolean targetArchived = !selected.archived();
        runAsync(
                targetArchived ? "Archiving project..." : "Restoring project...",
                () -> tenantApiClient.setProjectArchived(session.accessToken(), selected.id(), targetArchived),
                updated -> loadProjects(ws.id())
        );
    }

    private void promptAcceptInvitation() {
        String token = JOptionPane.showInputDialog(this, "Paste Invitation Token:", "Accept Invitation", JOptionPane.PLAIN_MESSAGE);
        if (token == null || token.isBlank()) {
            return;
        }
        runAsync(
                "Accepting invitation...",
                () -> tenantApiClient.acceptInvitation(session.accessToken(), new AcceptInvitationRequest(token.trim())),
                accepted -> loadOrganizations(accepted.organizationId())
        );
    }

    private void performLogout() {
        signOutButton.setEnabled(false);
        runAsync(
                "Signing out...",
                () -> {
                    try {
                        authApiClient.logout(session.accessToken(), new RefreshTokenRequest(session.refreshToken()));
                    } catch (Exception ignored) {
                        // Return to login screen even if server logout call fails
                    }
                    return Boolean.TRUE;
                },
                ignored -> {
                    dispose();
                    AuthFrame authFrame = new AuthFrame(
                            config,
                            authApiClient,
                            nextSession -> new MainFrame(
                                    config, nextSession, authApiClient, tenantApiClient, boardApiClient, taskApiClient
                            ).setVisible(true)
                    );
                    authFrame.setVisible(true);
                }
        );
    }

    private void selectMatchingOrg(List<OrganizationDto> orgs, Long preferredId) {
        if (preferredId == null) {
            return;
        }
        for (int i = 0; i < orgs.size(); i++) {
            if (orgs.get(i).id().equals(preferredId)) {
                orgCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    private void selectMatchingWorkspace(List<WorkspaceDto> workspaces, Long preferredId) {
        if (preferredId == null) {
            return;
        }
        for (int i = 0; i < workspaces.size(); i++) {
            if (workspaces.get(i).id().equals(preferredId)) {
                workspaceCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    private <T> void runAsync(String pendingMessage, Supplier<T> task, Consumer<T> onSuccess) {
        showStatus(pendingMessage, false);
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
                    showStatus("Operation interrupted.", true);
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    String msg = cause != null && cause.getMessage() != null ? cause.getMessage() : "Request failed";
                    showStatus(msg, true);
                }
            }
        };
        worker.execute();
    }

    private void showStatus(String message, boolean isError) {
        statusLabel.setForeground(isError ? new Color(215, 75, 75) : new Color(75, 165, 115));
        statusLabel.setText(message);
    }
}
