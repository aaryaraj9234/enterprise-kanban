package com.kanban.client.view;

import com.kanban.client.api.AuthApiClient;
import com.kanban.client.config.ClientConfig;
import com.kanban.client.config.ThemeManager;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.RefreshTokenRequest;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;

/**
 * Initial desktop application frame established during multi-module bootstrap.
 */
public class StartupFrame extends JFrame {

    public StartupFrame(ClientConfig config) {
        this(config, null, null);
    }

    public StartupFrame(ClientConfig config, AuthResponse session, AuthApiClient authApiClient) {
        super("Enterprise Kanban Platform");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(960, 640));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(16, 16));

        JPanel container = new JPanel();
        container.setLayout(new BoxLayout(container, BoxLayout.Y_AXIS));
        container.setBorder(BorderFactory.createEmptyBorder(32, 32, 32, 32));

        JLabel title = new JLabel("Enterprise Kanban Desktop Client", SwingConstants.LEFT);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));

        String sessionText = session != null && session.user() != null
                ? "Signed in as: " + session.user().fullName() + " (@" + session.user().username() + ", "
                + session.user().systemRole() + ")"
                : "Not signed in";
        JLabel sessionLabel = new JLabel(sessionText, SwingConstants.LEFT);
        JLabel subtitle = new JLabel("Server target: " + config.serverBaseUrl(), SwingConstants.LEFT);
        JLabel cacheLabel = new JLabel("Local SQLite cache: " + config.localCachePath(), SwingConstants.LEFT);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setAlignmentX(LEFT_ALIGNMENT);

        JButton toggleThemeButton = new JButton("Toggle Light / Dark Theme");
        toggleThemeButton.addActionListener(e -> ThemeManager.toggle());
        actions.add(toggleThemeButton);

        if (session != null && authApiClient != null) {
            JButton logoutButton = new JButton("Sign Out");
            logoutButton.addActionListener(e -> performLogout(config, session, authApiClient, logoutButton));
            actions.add(logoutButton);
        }

        container.add(title);
        container.add(Box.createVerticalStrut(12));
        container.add(sessionLabel);
        container.add(Box.createVerticalStrut(6));
        container.add(subtitle);
        container.add(Box.createVerticalStrut(6));
        container.add(cacheLabel);
        container.add(Box.createVerticalStrut(20));
        container.add(actions);

        add(container, BorderLayout.CENTER);
    }

    private void performLogout(
            ClientConfig config,
            AuthResponse session,
            AuthApiClient authApiClient,
            JButton logoutButton
    ) {
        logoutButton.setEnabled(false);
        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() {
                try {
                    authApiClient.logout(session.accessToken(), new RefreshTokenRequest(session.refreshToken()));
                } catch (Exception ignored) {
                    // Proceed back to AuthFrame even if server is unreachable during sign-out
                }
                return null;
            }

            @Override
            protected void done() {
                dispose();
                AuthFrame authFrame = new AuthFrame(
                        config,
                        authApiClient,
                        nextSession -> new StartupFrame(config, nextSession, authApiClient).setVisible(true)
                );
                authFrame.setVisible(true);
            }
        };
        worker.execute();
    }
}
