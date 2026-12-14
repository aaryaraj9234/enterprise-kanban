package com.kanban.client.view;

import com.kanban.client.api.AnalyticsApiClient;
import com.kanban.client.api.AuthApiClient;
import com.kanban.client.api.BoardApiClient;
import com.kanban.client.api.CollaborationApiClient;
import com.kanban.client.api.NotificationApiClient;
import com.kanban.client.api.SearchAndExportApiClient;
import com.kanban.client.api.StompRealtimeClient;
import com.kanban.client.api.SyncApiClient;
import com.kanban.client.api.TaskApiClient;
import com.kanban.client.api.TenantApiClient;
import com.kanban.client.cache.LocalCacheService;
import com.kanban.client.cache.SyncManager;
import com.kanban.client.command.CommandManager;
import com.kanban.client.config.ClientConfig;
import com.kanban.client.config.ThemeManager;
import com.kanban.common.dto.AcceptInvitationRequest;
import com.kanban.common.dto.AnalyticsOverviewDto;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.DomainEventEnvelope;
import com.kanban.common.dto.DuplicateProjectRequest;
import com.kanban.common.dto.HealthStatusDto;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RefreshTokenRequest;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.WorkspaceDto;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Primary desktop shell frame providing organization/workspace switching and project management.
 */
public class MainFrame extends JFrame {

    private static final String CARD_BOARD = "BOARD";
    private static final String CARD_LIST = "LIST";
    private static final String CARD_TIMELINE = "TIMELINE";
    private static final String CARD_CALENDAR = "CALENDAR";
    private static final String CARD_WORKLOAD = "WORKLOAD";
    private static final String CARD_ANALYTICS = "ANALYTICS";

    private final ClientConfig config;
    private final AuthResponse session;
    private final AuthApiClient authApiClient;
    private final TenantApiClient tenantApiClient;
    private final BoardApiClient boardApiClient;
    private final TaskApiClient taskApiClient;
    private final SearchAndExportApiClient searchAndExportApiClient;
    private final NotificationApiClient notificationApiClient;
    private final AnalyticsApiClient analyticsApiClient;
    private final CollaborationApiClient collaborationApiClient;
    private final StompRealtimeClient stompRealtimeClient;
    private final SyncManager syncManager;
    private final CommandManager commandManager;
    private final BoardViewPanel boardViewPanel;
    private final ListViewPanel listViewPanel;
    private final TimelineGanttPanel timelineGanttPanel;
    private final CalendarViewPanel calendarViewPanel;
    private final WorkloadViewPanel workloadViewPanel;
    private final AnalyticsPanel analyticsPanel = new AnalyticsPanel();

    private final CardLayout viewCardLayout = new CardLayout();
    private final JPanel viewCardsPanel = new JPanel(viewCardLayout);
    private final JButton boardTabButton = new JButton("Board");
    private final JButton listTabButton = new JButton("List");
    private final JButton timelineTabButton = new JButton("Timeline");
    private final JButton calendarTabButton = new JButton("Calendar");
    private final JButton workloadTabButton = new JButton("Workload");
    private final JButton analyticsTabButton = new JButton("Analytics");

    private final JComboBox<OrganizationDto> orgCombo = new JComboBox<>();
    private final JComboBox<WorkspaceDto> workspaceCombo = new JComboBox<>();
    private final DefaultListModel<ProjectDto> projectListModel = new DefaultListModel<>();
    private final JList<ProjectDto> projectList = new JList<>(projectListModel);
    private final JCheckBox includeArchivedCheck = new JCheckBox("Show Archived");
    private final JLabel statusLabel = new JLabel(" ");
    private final JLabel presenceLabel = new JLabel("Active: -");
    private final JLabel connectionBadgeLabel = new JLabel("CHECKING...");

    private final JButton newOrgButton = new JButton("+ Org");
    private final JButton orgAdminButton = new JButton("Org Admin");
    private final JButton newWorkspaceButton = new JButton("+ Workspace");
    private final JButton wsSettingsButton = new JButton("WS Settings");
    private final JButton newProjectButton = new JButton("+ New Project");
    private final JButton importBackupButton = new JButton("Import Backup");
    private final JButton duplicateProjectButton = new JButton("Duplicate");
    private final JButton toggleArchiveButton = new JButton("Archive / Restore");
    private final JButton projectSettingsButton = new JButton("Settings");
    private final JButton labelsButton = new JButton("Labels");
    private final JButton workflowsButton = new JButton("Workflows");
    private final JButton automationsButton = new JButton("Automations");
    private final JButton acceptInviteButton = new JButton("Join via Invite");
    private final JButton notificationsButton = new JButton("Notifications");
    private final JButton profileButton = new JButton("Account");
    private final JButton undoButton = new JButton("Undo");
    private final JButton redoButton = new JButton("Redo");
    private final JButton syncButton = new JButton("Sync Queue");
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton signOutButton = new JButton("Sign Out");

    private boolean suppressingComboEvents;
    private String activeViewCard = CARD_BOARD;

    public MainFrame(
            ClientConfig config,
            AuthResponse session,
            AuthApiClient authApiClient,
            TenantApiClient tenantApiClient,
            BoardApiClient boardApiClient,
            TaskApiClient taskApiClient
    ) {
        this(
                config,
                session,
                authApiClient,
                tenantApiClient,
                boardApiClient,
                taskApiClient,
                new SearchAndExportApiClient(config),
                new NotificationApiClient(config),
                new AnalyticsApiClient(config),
                new CollaborationApiClient(config),
                new StompRealtimeClient(config),
                new SyncManager(new LocalCacheService(config.localCachePath()), new SyncApiClient(config)),
                new CommandManager()
        );
    }

    public MainFrame(
            ClientConfig config,
            AuthResponse session,
            AuthApiClient authApiClient,
            TenantApiClient tenantApiClient,
            BoardApiClient boardApiClient,
            TaskApiClient taskApiClient,
            SearchAndExportApiClient searchAndExportApiClient,
            NotificationApiClient notificationApiClient,
            AnalyticsApiClient analyticsApiClient,
            CollaborationApiClient collaborationApiClient,
            StompRealtimeClient stompRealtimeClient,
            SyncManager syncManager,
            CommandManager commandManager
    ) {
        super("Enterprise Kanban Platform");
        this.config = config;
        this.session = session;
        this.authApiClient = authApiClient;
        this.tenantApiClient = tenantApiClient;
        this.boardApiClient = boardApiClient;
        this.taskApiClient = taskApiClient;
        this.searchAndExportApiClient = searchAndExportApiClient;
        this.notificationApiClient = notificationApiClient;
        this.analyticsApiClient = analyticsApiClient;
        this.collaborationApiClient = collaborationApiClient;
        this.stompRealtimeClient = stompRealtimeClient;
        this.syncManager = syncManager;
        this.commandManager = commandManager;
        this.boardViewPanel = new BoardViewPanel(
                boardApiClient,
                taskApiClient,
                session.accessToken(),
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        this.boardViewPanel.setCommandManager(commandManager, this::updateUndoRedoButtons);
        this.boardViewPanel.setOnTaskSelected(this::openTaskDetailDialog);
        this.boardViewPanel.setCacheService(syncManager.cacheService());
        this.boardViewPanel.setSyncManager(syncManager);
        this.listViewPanel = new ListViewPanel(
                searchAndExportApiClient,
                session.accessToken(),
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        this.listViewPanel.setTaskApiClient(taskApiClient);
        this.listViewPanel.setBoardApiClient(boardApiClient);
        this.listViewPanel.setOnTaskSelected(this::openTaskDetailDialog);
        this.timelineGanttPanel = new TimelineGanttPanel(
                searchAndExportApiClient,
                collaborationApiClient,
                session.accessToken(),
                err -> showStatus(err, true)
        );
        this.timelineGanttPanel.setOnTaskSelected(this::openTaskDetailDialog);
        this.calendarViewPanel = new CalendarViewPanel(
                searchAndExportApiClient,
                session.accessToken(),
                err -> showStatus(err, true)
        );
        this.calendarViewPanel.setOnTaskSelected(this::openTaskDetailDialog);
        this.workloadViewPanel = new WorkloadViewPanel(
                analyticsApiClient,
                collaborationApiClient,
                session.accessToken(),
                err -> showStatus(err, true)
        );
        this.analyticsPanel.setRangeListener(
                (from, to) -> loadAnalyticsForProject(projectList.getSelectedValue(), from, to),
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
        registerKeyboardShortcuts();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                stompRealtimeClient.disconnect();
            }
        });
        updateUndoRedoButtons();
        loadOrganizations(null);
        refreshUnreadCount();
        refreshHealthStatus();
        connectLiveSync();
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

        rightActions.add(undoButton);
        rightActions.add(redoButton);
        rightActions.add(syncButton);
        rightActions.add(notificationsButton);
        rightActions.add(profileButton);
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

        JPanel orgActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        orgActions.setAlignmentX(LEFT_ALIGNMENT);
        orgActions.add(newOrgButton);
        orgActions.add(orgAdminButton);

        JLabel wsHeader = new JLabel("Workspace");
        wsHeader.setFont(wsHeader.getFont().deriveFont(Font.BOLD));
        wsHeader.setAlignmentX(LEFT_ALIGNMENT);

        workspaceCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        workspaceCombo.setAlignmentX(LEFT_ALIGNMENT);

        JPanel wsActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        wsActions.setAlignmentX(LEFT_ALIGNMENT);
        wsActions.add(newWorkspaceButton);
        wsActions.add(wsSettingsButton);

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
        toolbar.add(importBackupButton);
        toolbar.add(duplicateProjectButton);
        toolbar.add(toggleArchiveButton);
        toolbar.add(projectSettingsButton);
        toolbar.add(labelsButton);
        toolbar.add(workflowsButton);
        toolbar.add(automationsButton);

        header.add(projectsTitle, BorderLayout.WEST);
        header.add(toolbar, BorderLayout.EAST);

        viewCardsPanel.add(boardViewPanel, CARD_BOARD);
        viewCardsPanel.add(listViewPanel, CARD_LIST);
        viewCardsPanel.add(timelineGanttPanel, CARD_TIMELINE);
        viewCardsPanel.add(calendarViewPanel, CARD_CALENDAR);
        viewCardsPanel.add(workloadViewPanel, CARD_WORKLOAD);
        viewCardsPanel.add(analyticsPanel, CARD_ANALYTICS);

        JPanel workspaceArea = new JPanel(new BorderLayout(8, 8));
        JPanel viewSwitcherBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        viewSwitcherBar.add(boardTabButton);
        viewSwitcherBar.add(listTabButton);
        viewSwitcherBar.add(timelineTabButton);
        viewSwitcherBar.add(calendarTabButton);
        viewSwitcherBar.add(workloadTabButton);
        viewSwitcherBar.add(analyticsTabButton);
        workspaceArea.add(viewSwitcherBar, BorderLayout.NORTH);
        workspaceArea.add(viewCardsPanel, BorderLayout.CENTER);

        JSplitPane splitPane = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(projectList),
                workspaceArea
        );
        splitPane.setDividerLocation(150);
        splitPane.setResizeWeight(0.25);

        center.add(header, BorderLayout.NORTH);
        center.add(splitPane, BorderLayout.CENTER);
        return center;
    }

    private JPanel buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout(8, 0));
        bar.setBorder(BorderFactory.createEmptyBorder(0, 16, 10, 16));
        connectionBadgeLabel.setFont(connectionBadgeLabel.getFont().deriveFont(Font.BOLD, 11f));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.add(presenceLabel);
        right.add(connectionBadgeLabel);
        bar.add(statusLabel, BorderLayout.CENTER);
        bar.add(right, BorderLayout.EAST);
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
                ProjectDto selected = projectList.getSelectedValue();
                boardViewPanel.setProject(selected);
                listViewPanel.setProject(selected);
                timelineGanttPanel.setProject(selected);
                calendarViewPanel.setProject(selected);
                workloadViewPanel.setProject(selected);
                loadAnalyticsForProject(selected);
                stompRealtimeClient.subscribeProject(selected != null ? selected.id() : null);
            }
        });
        boardTabButton.addActionListener(e -> switchViewCard(CARD_BOARD));
        listTabButton.addActionListener(e -> switchViewCard(CARD_LIST));
        timelineTabButton.addActionListener(e -> switchViewCard(CARD_TIMELINE));
        calendarTabButton.addActionListener(e -> switchViewCard(CARD_CALENDAR));
        workloadTabButton.addActionListener(e -> switchViewCard(CARD_WORKLOAD));
        analyticsTabButton.addActionListener(e -> switchViewCard(CARD_ANALYTICS));
        notificationsButton.addActionListener(e -> openNotificationsDialog());
        profileButton.addActionListener(e -> openProfileDialog());
        orgAdminButton.addActionListener(e -> openOrgAdminDialog());
        projectSettingsButton.addActionListener(e -> openProjectSettingsDialog());
        labelsButton.addActionListener(e -> openLabelsDialog());
        workflowsButton.addActionListener(e -> openWorkflowBuilderDialog());
        automationsButton.addActionListener(e -> openAutomationDialog());
        undoButton.addActionListener(e -> executeUndo());
        redoButton.addActionListener(e -> executeRedo());
        syncButton.addActionListener(e -> openSyncConflictsDialog());
        refreshButton.addActionListener(e -> refreshWorkspaceTree());
        newOrgButton.addActionListener(e -> promptCreateOrganization());
        newWorkspaceButton.addActionListener(e -> promptCreateWorkspace());
        wsSettingsButton.addActionListener(e -> openWorkspaceSettingsDialog());
        newProjectButton.addActionListener(e -> promptCreateProject());
        importBackupButton.addActionListener(e -> promptImportProjectBackup());
        duplicateProjectButton.addActionListener(e -> promptDuplicateProject());
        toggleArchiveButton.addActionListener(e -> toggleArchiveSelectedProject());
        acceptInviteButton.addActionListener(e -> promptAcceptInvitation());
        signOutButton.addActionListener(e -> performLogout());
    }

    private void refreshWorkspaceTree() {
        OrganizationDto selected = (OrganizationDto) orgCombo.getSelectedItem();
        loadOrganizations(selected != null ? selected.id() : null);
        refreshHealthStatus();
    }

    private void registerKeyboardShortcuts() {
        undoButton.setToolTipText("Undo last command (Ctrl+Z)");
        redoButton.setToolTipText("Redo last undone command (Ctrl+Y / Ctrl+Shift+Z)");
        refreshButton.setToolTipText("Refresh organizations and active views (F5 / Ctrl+R)");

        var rootPane = getRootPane();
        var inputMap = rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        var actionMap = rootPane.getActionMap();

        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK), "kanban-undo");
        actionMap.put("kanban-undo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                executeUndo();
            }
        });

        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_Y, InputEvent.CTRL_DOWN_MASK), "kanban-redo");
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
                "kanban-redo");
        actionMap.put("kanban-redo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                executeRedo();
            }
        });

        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "kanban-refresh");
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK), "kanban-refresh");
        actionMap.put("kanban-refresh", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                refreshWorkspaceTree();
            }
        });
    }

    private void loadOrganizations(Long preferredOrgId) {
        List<OrganizationDto> cachedOrgs = new ArrayList<>();
        for (int i = 0; i < orgCombo.getItemCount(); i++) {
            OrganizationDto existing = orgCombo.getItemAt(i);
            if (existing != null) {
                cachedOrgs.add(existing);
            }
        }
        runAsync(
                "Loading organizations...",
                () -> {
                    try {
                        return tenantApiClient.listOrganizations(session.accessToken());
                    } catch (AuthApiClient.ApiException ex) {
                        if (ex.statusCode() == 0 && !cachedOrgs.isEmpty()) {
                            return cachedOrgs;
                        }
                        throw ex;
                    }
                },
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
                () -> {
                    try {
                        List<WorkspaceDto> workspaces = tenantApiClient.listWorkspaces(session.accessToken(), orgId);
                        workspaces.forEach(syncManager.cacheService()::cacheWorkspace);
                        return workspaces;
                    } catch (AuthApiClient.ApiException ex) {
                        if (ex.statusCode() == 0) {
                            return syncManager.cacheService().listCachedWorkspaces(orgId);
                        }
                        throw ex;
                    }
                },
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
                () -> {
                    try {
                        List<ProjectDto> projects = tenantApiClient.listProjects(
                                session.accessToken(), workspaceId, includeArchived);
                        projects.forEach(syncManager.cacheService()::cacheProject);
                        return projects;
                    } catch (AuthApiClient.ApiException ex) {
                        if (ex.statusCode() == 0) {
                            return syncManager.cacheService().listCachedProjects(workspaceId, includeArchived);
                        }
                        throw ex;
                    }
                },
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
        List<ProjectDto> templates = new ArrayList<>();
        for (int i = 0; i < projectListModel.size(); i++) {
            ProjectDto candidate = projectListModel.get(i);
            if (candidate.template() && !candidate.archived()) {
                templates.add(candidate);
            }
        }

        JTextField keyField = new JTextField(10);
        JTextField nameField = new JTextField(20);
        JCheckBox markTemplateCheck = new JCheckBox("Mark as project template");
        JComboBox<String> templateCombo = new JComboBox<>();
        templateCombo.addItem("(Blank Project)");
        templates.forEach(t -> templateCombo.addItem("[" + t.projectKey() + "] " + t.name()));

        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Source Template:"));
        form.add(templateCombo);
        form.add(new JLabel("Project Key (e.g. KAN):"));
        form.add(keyField);
        form.add(new JLabel("Project Name:"));
        form.add(nameField);
        form.add(new JLabel(""));
        form.add(markTemplateCheck);

        if (JOptionPane.showConfirmDialog(this, form, "New Project",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        String key = keyField.getText() == null ? "" : keyField.getText().trim().toUpperCase();
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (key.isEmpty() || name.isEmpty()) {
            showStatus("Project key and name are required.", true);
            return;
        }
        int selectedTemplateIdx = templateCombo.getSelectedIndex() - 1;
        if (selectedTemplateIdx >= 0 && selectedTemplateIdx < templates.size()) {
            ProjectDto source = templates.get(selectedTemplateIdx);
            runAsync(
                    "Creating project from template [" + source.projectKey() + "]...",
                    () -> tenantApiClient.duplicateProject(
                            session.accessToken(),
                            source.id(),
                            new DuplicateProjectRequest(key, name)
                    ),
                    created -> loadProjects(ws.id())
            );
            return;
        }
        boolean isTemplate = markTemplateCheck.isSelected();
        runAsync(
                "Creating project...",
                () -> tenantApiClient.createProject(
                        session.accessToken(),
                        ws.id(),
                        new CreateProjectRequest(key, name, null, null, null, null, null, isTemplate)
                ),
                created -> loadProjects(ws.id())
        );
    }

    private void promptImportProjectBackup() {
        WorkspaceDto ws = (WorkspaceDto) workspaceCombo.getSelectedItem();
        if (ws == null) {
            showStatus("Select a workspace first.", true);
            return;
        }
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = chooser.getSelectedFile();
        String overrideKey = JOptionPane.showInputDialog(this,
                "Target Project Key (leave blank to reuse key from backup):", "Import Project JSON",
                JOptionPane.PLAIN_MESSAGE);
        if (overrideKey == null) {
            return;
        }
        runAsync(
                "Restoring project backup from " + file.getName() + "...",
                () -> {
                    try {
                        return searchAndExportApiClient.importProjectJson(
                                session.accessToken(),
                                ws.id(),
                                file.getName(),
                                Files.readAllBytes(file.toPath()),
                                overrideKey,
                                null
                        );
                    } catch (java.io.IOException ex) {
                        throw new IllegalStateException("Failed to read backup file: " + ex.getMessage(), ex);
                    }
                },
                restored -> {
                    loadProjects(ws.id());
                    showStatus("Restored project [" + restored.projectKey() + "] from backup.", false);
                }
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
                    stompRealtimeClient.disconnect();
                    dispose();
                    AuthFrame authFrame = new AuthFrame(
                            config,
                            authApiClient,
                            nextSession -> new MainFrame(
                                    config, nextSession, authApiClient, tenantApiClient, boardApiClient, taskApiClient,
                                    searchAndExportApiClient, notificationApiClient, analyticsApiClient,
                                    collaborationApiClient, stompRealtimeClient, syncManager, commandManager
                            ).setVisible(true)
                    );
                    authFrame.setVisible(true);
                }
        );
    }

    private void connectLiveSync() {
        stompRealtimeClient.connect(
                session.accessToken(),
                event -> SwingUtilities.invokeLater(() -> handleLiveEvent(event)),
                msg -> SwingUtilities.invokeLater(() -> showStatus(msg, false))
        );
    }

    private void handleLiveEvent(DomainEventEnvelope event) {
        if (event == null) {
            return;
        }
        ProjectDto selected = projectList.getSelectedValue();
        if ("PRESENCE_UPDATE".equals(event.eventType())) {
            if (selected != null && selected.id().equals(event.projectId())) {
                String active = event.summary() == null || event.summary().isBlank() ? "-" : event.summary();
                presenceLabel.setText("Active: " + active);
            }
            return;
        }
        showStatus("Live sync [" + event.eventType() + "] by @" + event.actorUsername() + ": " + event.summary(), false);
        if (selected != null && selected.id().equals(event.projectId())) {
            reloadActiveProjectViews();
            refreshUnreadCount();
        }
    }

    private void switchViewCard(String card) {
        this.activeViewCard = card;
        viewCardLayout.show(viewCardsPanel, card);
        ProjectDto selected = projectList.getSelectedValue();
        if (CARD_ANALYTICS.equals(card)) {
            loadAnalyticsForProject(selected);
        } else if (CARD_LIST.equals(card)) {
            listViewPanel.reload();
        } else if (CARD_TIMELINE.equals(card)) {
            timelineGanttPanel.reload();
        } else if (CARD_CALENDAR.equals(card)) {
            calendarViewPanel.reload();
        } else if (CARD_WORKLOAD.equals(card)) {
            workloadViewPanel.reload();
        }
    }

    private void openTaskDetailDialog(TaskDto task) {
        if (task == null) {
            return;
        }
        TaskDetailDialog dialog = new TaskDetailDialog(
                this,
                taskApiClient,
                collaborationApiClient,
                tenantApiClient,
                syncManager,
                session.accessToken(),
                task,
                this::reloadActiveProjectViews,
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
    }

    private void openAutomationDialog() {
        ProjectDto selected = projectList.getSelectedValue();
        if (selected == null) {
            showStatus("Select a project first.", true);
            return;
        }
        AutomationDialog dialog = new AutomationDialog(
                this,
                collaborationApiClient,
                session.accessToken(),
                selected,
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
    }

    private void openProfileDialog() {
        ProfileDialog dialog = new ProfileDialog(
                this,
                authApiClient,
                session.accessToken(),
                session.user(),
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
    }

    private void openWorkflowBuilderDialog() {
        ProjectDto selected = projectList.getSelectedValue();
        if (selected == null) {
            showStatus("Select a project first.", true);
            return;
        }
        WorkflowBuilderDialog dialog = new WorkflowBuilderDialog(
                this,
                boardApiClient,
                session.accessToken(),
                selected,
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
        boardViewPanel.reload();
    }

    private void openOrgAdminDialog() {
        OrganizationDto selected = (OrganizationDto) orgCombo.getSelectedItem();
        if (selected == null) {
            showStatus("Select an organization first.", true);
            return;
        }
        OrganizationAdminDialog dialog = new OrganizationAdminDialog(
                this,
                tenantApiClient,
                session.accessToken(),
                selected,
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
    }

    private void openWorkspaceSettingsDialog() {
        OrganizationDto org = (OrganizationDto) orgCombo.getSelectedItem();
        WorkspaceDto selected = (WorkspaceDto) workspaceCombo.getSelectedItem();
        if (org == null || selected == null) {
            showStatus("Select a workspace first.", true);
            return;
        }
        WorkspaceSettingsDialog dialog = new WorkspaceSettingsDialog(
                this,
                tenantApiClient,
                session.accessToken(),
                selected,
                () -> loadWorkspaces(org.id(), selected.id()),
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
    }

    private void openLabelsDialog() {
        ProjectDto selected = projectList.getSelectedValue();
        if (selected == null) {
            showStatus("Select a project first.", true);
            return;
        }
        LabelsDialog dialog = new LabelsDialog(
                this,
                tenantApiClient,
                session.accessToken(),
                selected,
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
    }

    private void openProjectSettingsDialog() {
        ProjectDto selected = projectList.getSelectedValue();
        WorkspaceDto ws = (WorkspaceDto) workspaceCombo.getSelectedItem();
        if (selected == null) {
            showStatus("Select a project first.", true);
            return;
        }
        ProjectSettingsDialog dialog = new ProjectSettingsDialog(
                this,
                tenantApiClient,
                searchAndExportApiClient,
                session.accessToken(),
                selected,
                () -> loadProjects(ws != null ? ws.id() : null),
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
    }

    private void refreshHealthStatus() {
        new SwingWorker<HealthSyncResult, Void>() {
            @Override
            protected HealthSyncResult doInBackground() {
                HealthStatusDto health = tenantApiClient.checkHealth();
                int synced = 0;
                int conflicts = 0;
                if (!syncManager.cacheService().listPendingMutations().isEmpty()) {
                    var results = syncManager.flushPendingMutations(session.accessToken());
                    for (var r : results) {
                        if (r.status() == com.kanban.common.enums.SyncStatus.SYNCED) {
                            synced++;
                        } else {
                            conflicts++;
                        }
                    }
                }
                return new HealthSyncResult(health, synced, conflicts);
            }

            @Override
            protected void done() {
                try {
                    HealthSyncResult res = get();
                    connectionBadgeLabel.setText("ONLINE (" + res.health().status() + ")");
                    connectionBadgeLabel.setForeground(new Color(22, 163, 74));
                    if (res.synced() > 0 || res.conflicts() > 0) {
                        reloadActiveProjectViews();
                        showStatus("Auto-sync complete: " + res.synced() + " synced, "
                                + res.conflicts() + " conflict(s).", res.conflicts() > 0);
                    }
                } catch (Exception ignored) {
                    connectionBadgeLabel.setText("OFFLINE (SQLite Cache)");
                    connectionBadgeLabel.setForeground(new Color(220, 38, 38));
                }
            }
        }.execute();
    }

    private record HealthSyncResult(HealthStatusDto health, int synced, int conflicts) {
    }

    private void loadAnalyticsForProject(ProjectDto project) {
        LocalDate from = null;
        LocalDate to = null;
        try {
            from = analyticsPanel.getFromDateOrNull();
            to = analyticsPanel.getToDateOrNull();
        } catch (Exception ignored) {
            // Fall back to unfiltered analytics if date inputs are incomplete
        }
        loadAnalyticsForProject(project, from, to);
    }

    private void loadAnalyticsForProject(ProjectDto project, LocalDate from, LocalDate to) {
        if (project == null) {
            analyticsPanel.render(null);
            return;
        }
        runAsync(
                "Loading analytics...",
                () -> analyticsApiClient.getProjectOverview(session.accessToken(), project.id(), from, to),
                analyticsPanel::render
        );
    }

    private void openNotificationsDialog() {
        NotificationDialog dialog = new NotificationDialog(
                this,
                notificationApiClient,
                session.accessToken(),
                this::refreshUnreadCount,
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
    }

    private void refreshUnreadCount() {
        new SwingWorker<Long, Void>() {
            @Override
            protected Long doInBackground() {
                return notificationApiClient.unreadCount(session.accessToken());
            }

            @Override
            protected void done() {
                try {
                    long count = get();
                    notificationsButton.setText("Notifications (" + count + ")");
                } catch (Exception ignored) {
                    notificationsButton.setText("Notifications");
                }
            }
        }.execute();
    }

    private void updateUndoRedoButtons() {
        undoButton.setEnabled(commandManager.canUndo());
        redoButton.setEnabled(commandManager.canRedo());
    }

    private void executeUndo() {
        if (!commandManager.canUndo()) {
            return;
        }
        runAsync(
                "Undoing last action...",
                commandManager::undo,
                desc -> {
                    updateUndoRedoButtons();
                    reloadActiveProjectViews();
                    if (desc != null) {
                        showStatus("Undid: " + desc, false);
                    }
                }
        );
    }

    private void executeRedo() {
        if (!commandManager.canRedo()) {
            return;
        }
        runAsync(
                "Redoing action...",
                commandManager::redo,
                desc -> {
                    updateUndoRedoButtons();
                    reloadActiveProjectViews();
                    if (desc != null) {
                        showStatus("Redid: " + desc, false);
                    }
                }
        );
    }

    private void reloadActiveProjectViews() {
        boardViewPanel.reload();
        listViewPanel.reload();
        timelineGanttPanel.reload();
        calendarViewPanel.reload();
        workloadViewPanel.reload();
        if (CARD_ANALYTICS.equals(activeViewCard)) {
            loadAnalyticsForProject(projectList.getSelectedValue());
        }
    }

    private void openSyncConflictsDialog() {
        SyncConflictsDialog dialog = new SyncConflictsDialog(
                this,
                syncManager,
                session.accessToken(),
                this::reloadActiveProjectViews,
                msg -> showStatus(msg, false),
                err -> showStatus(err, true)
        );
        dialog.setVisible(true);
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
