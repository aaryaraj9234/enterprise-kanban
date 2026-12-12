package com.kanban.client.view;

import com.kanban.client.cache.LocalCacheService.QueuedMutationEntry;
import com.kanban.client.cache.SyncManager;
import com.kanban.common.dto.SyncResultDto;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.util.List;
import java.util.function.Consumer;

/**
 * Dialog inspecting offline queued mutations, server 409 conflicts, and retry/discard controls.
 */
public class SyncConflictsDialog extends JDialog {

    private static final String[] COLUMNS = {
            "Operation ID", "Type", "Task ID", "Base Version", "Status", "Retries", "Last Error"
    };

    private final SyncManager syncManager;
    private final String accessToken;
    private final Runnable onSynced;
    private final Consumer<String> onInfo;
    private final Consumer<String> onError;

    private final DefaultTableModel model = new DefaultTableModel(COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final JButton syncPendingButton = new JButton("Flush Pending");
    private final JButton rebaseRetryButton = new JButton("Update Base Version & Retry");
    private final JButton discardButton = new JButton("Discard Selected");
    private List<QueuedMutationEntry> entries = List.of();

    public SyncConflictsDialog(
            Frame owner,
            SyncManager syncManager,
            String accessToken,
            Runnable onSynced,
            Consumer<String> onInfo,
            Consumer<String> onError
    ) {
        super(owner, "Offline Mutation Queue & Conflict Resolution", true);
        this.syncManager = syncManager;
        this.accessToken = accessToken;
        this.onSynced = onSynced;
        this.onInfo = onInfo;
        this.onError = onError;

        setSize(760, 400);
        setLocationRelativeTo(owner);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());
        controls.add(rebaseRetryButton);
        controls.add(discardButton);
        controls.add(syncPendingButton);
        controls.add(closeBtn);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        root.add(new JScrollPane(table), BorderLayout.CENTER);
        root.add(controls, BorderLayout.SOUTH);
        setContentPane(root);

        syncPendingButton.addActionListener(e -> flushPending());
        rebaseRetryButton.addActionListener(e -> rebaseSelected());
        discardButton.addActionListener(e -> discardSelected());

        loadQueue();
    }

    private void loadQueue() {
        new SwingWorker<List<QueuedMutationEntry>, Void>() {
            @Override
            protected List<QueuedMutationEntry> doInBackground() {
                return syncManager.cacheService().listQueuedMutations();
            }

            @Override
            protected void done() {
                try {
                    entries = get();
                    model.setRowCount(0);
                    for (QueuedMutationEntry e : entries) {
                        model.addRow(new Object[]{
                                e.operationId(),
                                e.operationType().name(),
                                e.entityId(),
                                e.baseVersion() != null ? e.baseVersion() : "",
                                e.status().name(),
                                e.retryCount(),
                                e.lastError() != null ? e.lastError() : ""
                        });
                    }
                } catch (Exception ex) {
                    onError.accept("Failed to load offline queue: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void flushPending() {
        syncPendingButton.setEnabled(false);
        new SwingWorker<List<SyncResultDto>, Void>() {
            @Override
            protected List<SyncResultDto> doInBackground() {
                return syncManager.flushPendingMutations(accessToken);
            }

            @Override
            protected void done() {
                syncPendingButton.setEnabled(true);
                try {
                    List<SyncResultDto> results = get();
                    onInfo.accept("Processed " + results.size() + " offline mutation(s).");
                    loadQueue();
                    if (onSynced != null) {
                        onSynced.run();
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Sync failed: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void rebaseSelected() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= entries.size()) {
            onError.accept("Select a queued or conflicted mutation first.");
            return;
        }
        QueuedMutationEntry selected = entries.get(row);
        String defaultVer = selected.baseVersion() != null ? String.valueOf(selected.baseVersion() + 1) : "1";
        String input = JOptionPane.showInputDialog(this, "Enter server base version for retry:", defaultVer);
        if (input == null) {
            return;
        }
        Long version;
        try {
            version = input.isBlank() ? null : Long.parseLong(input.trim());
        } catch (NumberFormatException ex) {
            onError.accept("Base version must be a whole number.");
            return;
        }
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                syncManager.cacheService().retryMutation(selected.operationId(), version);
                return null;
            }

            @Override
            protected void done() {
                loadQueue();
                onInfo.accept("Reset operation " + selected.operationId() + " to PENDING.");
            }
        }.execute();
    }

    private void discardSelected() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= entries.size()) {
            onError.accept("Select an entry to discard.");
            return;
        }
        QueuedMutationEntry selected = entries.get(row);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                syncManager.cacheService().discardMutation(selected.operationId());
                return null;
            }

            @Override
            protected void done() {
                loadQueue();
                onInfo.accept("Discarded offline mutation " + selected.operationId() + ".");
            }
        }.execute();
    }
}
