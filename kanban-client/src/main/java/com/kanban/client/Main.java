package com.kanban.client;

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
import com.kanban.client.view.AuthFrame;
import com.kanban.client.view.MainFrame;

import javax.swing.SwingUtilities;

/**
 * Desktop client entry point. Initializes theme and launches UI strictly on the Swing EDT.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        ClientConfig config = ClientConfig.loadDefault();
        AuthApiClient authApiClient = new AuthApiClient(config);
        TenantApiClient tenantApiClient = new TenantApiClient(config);
        BoardApiClient boardApiClient = new BoardApiClient(config);
        TaskApiClient taskApiClient = new TaskApiClient(config);
        SearchAndExportApiClient searchAndExportApiClient = new SearchAndExportApiClient(config);
        NotificationApiClient notificationApiClient = new NotificationApiClient(config);
        AnalyticsApiClient analyticsApiClient = new AnalyticsApiClient(config);
        CollaborationApiClient collaborationApiClient = new CollaborationApiClient(config);
        StompRealtimeClient stompRealtimeClient = new StompRealtimeClient(config);
        LocalCacheService localCacheService = new LocalCacheService(config.localCachePath());
        SyncManager syncManager = new SyncManager(localCacheService, new SyncApiClient(config));
        CommandManager commandManager = new CommandManager();
        SwingUtilities.invokeLater(() -> {
            ThemeManager.apply(config.defaultTheme());
            AuthFrame authFrame = new AuthFrame(
                    config,
                    authApiClient,
                    session -> new MainFrame(
                            config, session, authApiClient, tenantApiClient, boardApiClient, taskApiClient,
                            searchAndExportApiClient, notificationApiClient, analyticsApiClient,
                            collaborationApiClient, stompRealtimeClient, syncManager, commandManager
                    ).setVisible(true)
            );
            authFrame.setVisible(true);
        });
    }
}
