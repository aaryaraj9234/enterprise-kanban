package com.kanban.client.view;

import com.kanban.client.api.NotificationApiClient;
import com.kanban.common.dto.NotificationDto;
import com.kanban.common.dto.NotificationPreferenceDto;
import com.kanban.common.dto.UpdateNotificationPreferenceRequest;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.util.List;
import java.util.function.Consumer;

/**
 * Dialog displaying in-app notifications with unread filtering and read acknowledgement actions.
 */
public class NotificationDialog extends JDialog {

    private final NotificationApiClient notificationApiClient;
    private final String accessToken;
    private final Runnable onUpdated;
    private final Consumer<String> onError;

    private final DefaultListModel<NotificationDto> listModel = new DefaultListModel<>();
    private final JList<NotificationDto> notificationList = new JList<>(listModel);
    private final JCheckBox unreadOnlyCheck = new JCheckBox("Unread only", false);
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton markReadButton = new JButton("Mark Selected Read");
    private final JButton markAllReadButton = new JButton("Mark All Read");
    private final JButton closeButton = new JButton("Close");

    private final JCheckBox onAssignCheck = new JCheckBox("Task assignments", true);
    private final JCheckBox onCommentCheck = new JCheckBox("New comments & replies", true);
    private final JCheckBox onMentionCheck = new JCheckBox("@Mentions", true);
    private final JCheckBox onDeadlineCheck = new JCheckBox("Approaching deadlines", true);
    private final JCheckBox onOverdueCheck = new JCheckBox("Overdue tasks", true);
    private final JButton savePrefsButton = new JButton("Save Preferences");
    private final JLabel prefsStatusLabel = new JLabel(" ");

    public NotificationDialog(
            Frame owner,
            NotificationApiClient notificationApiClient,
            String accessToken,
            Runnable onUpdated,
            Consumer<String> onError
    ) {
        super(owner, "Notifications", true);
        this.notificationApiClient = notificationApiClient;
        this.accessToken = accessToken;
        this.onUpdated = onUpdated;
        this.onError = onError;

        setSize(620, 420);
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        top.add(unreadOnlyCheck);
        top.add(refreshButton);

        notificationList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        notificationList.setCellRenderer(new NotificationCellRenderer());

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        bottom.add(markReadButton);
        bottom.add(markAllReadButton);

        JPanel inboxPanel = new JPanel(new BorderLayout(8, 8));
        inboxPanel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        inboxPanel.add(top, BorderLayout.NORTH);
        inboxPanel.add(new JScrollPane(notificationList), BorderLayout.CENTER);
        inboxPanel.add(bottom, BorderLayout.SOUTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Inbox", inboxPanel);
        tabs.addTab("Preferences", buildPreferencesTab());

        JPanel dialogFooter = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        dialogFooter.add(closeButton);

        root.add(tabs, BorderLayout.CENTER);
        root.add(dialogFooter, BorderLayout.SOUTH);
        setContentPane(root);

        wireActions();
        loadNotifications();
        loadPreferences();
    }

    private JPanel buildPreferencesTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel checks = new JPanel();
        checks.setLayout(new BoxLayout(checks, BoxLayout.Y_AXIS));
        checks.add(new JLabel("Choose which events trigger in-app notifications:"));
        checks.add(javax.swing.Box.createVerticalStrut(10));
        checks.add(onAssignCheck);
        checks.add(onCommentCheck);
        checks.add(onMentionCheck);
        checks.add(onDeadlineCheck);
        checks.add(onOverdueCheck);

        JPanel footer = new JPanel(new BorderLayout(8, 0));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.add(savePrefsButton);
        footer.add(prefsStatusLabel, BorderLayout.WEST);
        footer.add(buttons, BorderLayout.EAST);

        panel.add(checks, BorderLayout.NORTH);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private void wireActions() {
        unreadOnlyCheck.addActionListener(e -> loadNotifications());
        refreshButton.addActionListener(e -> loadNotifications());
        markReadButton.addActionListener(e -> markSelectedRead());
        markAllReadButton.addActionListener(e -> markAllRead());
        savePrefsButton.addActionListener(e -> savePreferences());
        closeButton.addActionListener(e -> dispose());
    }

    private void loadNotifications() {
        boolean unreadOnly = unreadOnlyCheck.isSelected();
        refreshButton.setEnabled(false);
        new SwingWorker<List<NotificationDto>, Void>() {
            @Override
            protected List<NotificationDto> doInBackground() {
                return notificationApiClient.listNotifications(accessToken, unreadOnly);
            }

            @Override
            protected void done() {
                refreshButton.setEnabled(true);
                try {
                    listModel.clear();
                    for (NotificationDto dto : get()) {
                        listModel.addElement(dto);
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to load notifications: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void markSelectedRead() {
        NotificationDto selected = notificationList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select a notification first.");
            return;
        }
        markReadButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                notificationApiClient.markRead(accessToken, selected.id());
                return null;
            }

            @Override
            protected void done() {
                markReadButton.setEnabled(true);
                try {
                    get();
                    loadNotifications();
                    if (onUpdated != null) {
                        onUpdated.run();
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to mark notification read: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void markAllRead() {
        markAllReadButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                notificationApiClient.markAllRead(accessToken);
                return null;
            }

            @Override
            protected void done() {
                markAllReadButton.setEnabled(true);
                try {
                    get();
                    loadNotifications();
                    if (onUpdated != null) {
                        onUpdated.run();
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to mark all notifications read: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void loadPreferences() {
        savePrefsButton.setEnabled(false);
        new SwingWorker<NotificationPreferenceDto, Void>() {
            @Override
            protected NotificationPreferenceDto doInBackground() {
                return notificationApiClient.getPreferences(accessToken);
            }

            @Override
            protected void done() {
                savePrefsButton.setEnabled(true);
                try {
                    NotificationPreferenceDto prefs = get();
                    if (prefs != null) {
                        onAssignCheck.setSelected(prefs.onAssign());
                        onCommentCheck.setSelected(prefs.onComment());
                        onMentionCheck.setSelected(prefs.onMention());
                        onDeadlineCheck.setSelected(prefs.onDeadline());
                        onOverdueCheck.setSelected(prefs.onOverdue());
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    prefsStatusLabel.setText("Could not load preferences: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void savePreferences() {
        UpdateNotificationPreferenceRequest request = new UpdateNotificationPreferenceRequest(
                onAssignCheck.isSelected(),
                onCommentCheck.isSelected(),
                onMentionCheck.isSelected(),
                onDeadlineCheck.isSelected(),
                onOverdueCheck.isSelected()
        );
        savePrefsButton.setEnabled(false);
        prefsStatusLabel.setText("Saving...");
        new SwingWorker<NotificationPreferenceDto, Void>() {
            @Override
            protected NotificationPreferenceDto doInBackground() {
                return notificationApiClient.updatePreferences(accessToken, request);
            }

            @Override
            protected void done() {
                savePrefsButton.setEnabled(true);
                try {
                    NotificationPreferenceDto updated = get();
                    prefsStatusLabel.setText(updated != null ? "Preferences saved." : "Saved.");
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    prefsStatusLabel.setText(" ");
                    onError.accept("Failed to update notification preferences: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private static final class NotificationCellRenderer extends JLabel implements ListCellRenderer<NotificationDto> {
        NotificationCellRenderer() {
            setOpaque(true);
            setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends NotificationDto> list,
                NotificationDto value,
                int index,
                boolean isSelected,
                boolean cellHasFocus
        ) {
            String prefix = value.read() ? "[READ] " : "[UNREAD] ";
            setText(prefix + value.title() + " — " + value.message() + " (" + value.type() + ")");
            setFont(list.getFont().deriveFont(value.read() ? Font.PLAIN : Font.BOLD));
            if (isSelected) {
                setBackground(list.getSelectionBackground());
                setForeground(list.getSelectionForeground());
            } else {
                setBackground(list.getBackground());
                setForeground(list.getForeground());
            }
            return this;
        }
    }
}
