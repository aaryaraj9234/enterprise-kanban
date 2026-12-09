package com.kanban.client;

import com.kanban.client.api.AuthApiClient;
import com.kanban.client.api.BoardApiClient;
import com.kanban.client.api.TaskApiClient;
import com.kanban.client.api.TenantApiClient;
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
        SwingUtilities.invokeLater(() -> {
            ThemeManager.apply(config.defaultTheme());
            AuthFrame authFrame = new AuthFrame(
                    config,
                    authApiClient,
                    session -> new MainFrame(
                            config, session, authApiClient, tenantApiClient, boardApiClient, taskApiClient
                    ).setVisible(true)
            );
            authFrame.setVisible(true);
        });
    }
}
