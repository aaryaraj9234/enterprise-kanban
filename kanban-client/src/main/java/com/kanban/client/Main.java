package com.kanban.client;

import com.kanban.client.config.ClientConfig;
import com.kanban.client.config.ThemeManager;
import com.kanban.client.view.StartupFrame;

import javax.swing.SwingUtilities;

/**
 * Desktop client entry point. Initializes theme and launches UI strictly on the Swing EDT.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        ClientConfig config = ClientConfig.loadDefault();
        SwingUtilities.invokeLater(() -> {
            ThemeManager.apply(config.defaultTheme());
            StartupFrame frame = new StartupFrame(config);
            frame.setVisible(true);
        });
    }
}
