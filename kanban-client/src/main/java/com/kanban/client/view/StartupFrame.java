package com.kanban.client.view;

import com.kanban.client.config.ClientConfig;
import com.kanban.client.config.ThemeManager;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;

/**
 * Initial desktop application frame established during multi-module bootstrap.
 */
public class StartupFrame extends JFrame {

    public StartupFrame(ClientConfig config) {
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

        JLabel subtitle = new JLabel("Server target: " + config.serverBaseUrl(), SwingConstants.LEFT);
        JLabel cacheLabel = new JLabel("Local SQLite cache: " + config.localCachePath(), SwingConstants.LEFT);

        JButton toggleThemeButton = new JButton("Toggle Light / Dark Theme");
        toggleThemeButton.addActionListener(e -> ThemeManager.toggle());

        container.add(title);
        container.add(Box.createVerticalStrut(12));
        container.add(subtitle);
        container.add(Box.createVerticalStrut(6));
        container.add(cacheLabel);
        container.add(Box.createVerticalStrut(20));
        container.add(toggleThemeButton);

        add(container, BorderLayout.CENTER);
    }
}
