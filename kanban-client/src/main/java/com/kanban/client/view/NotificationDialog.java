package com.kanban.client.view;

import com.kanban.client.api.NotificationApiClient;
import com.kanban.common.dto.NotificationDto;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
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
        bottom.add(closeButton);

        root.add(top, BorderLayout.NORTH);
        root.add(new JScrollPane(notificationList), BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        setContentPane(root);

        wireActions();
        loadNotifications();
    }

    private void wireActions() {
        unreadOnlyCheck.addActionListener(e -> loadNotifications());
        refreshButton.addActionListener(e -> loadNotifications());
        markReadButton.addActionListener(e -> markSelectedRead());
        markAllReadButton.addActionListener(e -> markAllRead());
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
