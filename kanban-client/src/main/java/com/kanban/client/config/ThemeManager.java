package com.kanban.client.config;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Window;

/**
 * Manages Light and Dark FlatLaf themes across all active Swing windows.
 */
public final class ThemeManager {

    private static final Logger log = LoggerFactory.getLogger(ThemeManager.class);
    private static ClientConfig.ThemeMode currentTheme = ClientConfig.ThemeMode.DARK;

    private ThemeManager() {
    }

    public static synchronized void apply(ClientConfig.ThemeMode mode) {
        try {
            if (mode == ClientConfig.ThemeMode.DARK) {
                UIManager.setLookAndFeel(new FlatDarkLaf());
            } else {
                UIManager.setLookAndFeel(new FlatLightLaf());
            }
            currentTheme = mode;
            FlatLaf.updateUI();
            for (Window window : Window.getWindows()) {
                SwingUtilities.updateComponentTreeUI(window);
            }
        } catch (Exception ex) {
            log.warn("Unable to apply FlatLaf theme {}; retaining current LookAndFeel", mode, ex);
        }
    }

    public static synchronized ClientConfig.ThemeMode currentTheme() {
        return currentTheme;
    }

    public static synchronized ClientConfig.ThemeMode toggle() {
        ClientConfig.ThemeMode next = currentTheme == ClientConfig.ThemeMode.DARK
                ? ClientConfig.ThemeMode.LIGHT
                : ClientConfig.ThemeMode.DARK;
        apply(next);
        return next;
    }
}
