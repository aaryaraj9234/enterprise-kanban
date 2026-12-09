package com.kanban.client.view;

import com.kanban.client.api.BoardApiClient;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.DuplicateBoardRequest;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.UpdateBoardColumnRequest;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Swing Kanban board canvas rendering project boards, ordered columns, color headers, and WIP limit controls.
 */
public class BoardViewPanel extends JPanel {

    private final BoardApiClient boardApiClient;
    private final String accessToken;
    private final Consumer<String> statusUpdater;
    private final Consumer<String> errorUpdater;

    private final JComboBox<BoardDto> boardCombo = new JComboBox<>();
    private final JPanel columnsCanvas = new JPanel();
    private final JButton newBoardButton = new JButton("+ Board");
    private final JButton duplicateBoardButton = new JButton("Duplicate Board");
    private final JButton archiveBoardButton = new JButton("Archive Board");

    private ProjectDto currentProject;
    private boolean suppressingEvents;

    public BoardViewPanel(
            BoardApiClient boardApiClient,
            String accessToken,
            Consumer<String> statusUpdater,
            Consumer<String> errorUpdater
    ) {
        this.boardApiClient = boardApiClient;
        this.accessToken = accessToken;
        this.statusUpdater = statusUpdater;
        this.errorUpdater = errorUpdater;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        boardCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof BoardDto b) {
                    setText(b.name() + (b.archived() ? " [ARCHIVED]" : ""));
                }
                return this;
            }
        });

        columnsCanvas.setLayout(new BoxLayout(columnsCanvas, BoxLayout.X_AXIS));
        columnsCanvas.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 4));

        add(buildToolbar(), BorderLayout.NORTH);
        add(new JScrollPane(columnsCanvas), BorderLayout.CENTER);
        wireActions();
    }

    private JPanel buildToolbar() {
        JPanel toolbar = new JPanel(new BorderLayout(8, 4));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.add(new JLabel("Board:"));
        boardCombo.setPreferredSize(new Dimension(220, 28));
        left.add(boardCombo);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.add(newBoardButton);
        right.add(duplicateBoardButton);
        right.add(archiveBoardButton);

        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);
        return toolbar;
    }

    private void wireActions() {
        boardCombo.addActionListener(e -> {
            if (!suppressingEvents) {
                renderSelectedBoard();
            }
        });
        newBoardButton.addActionListener(e -> promptCreateBoard());
        duplicateBoardButton.addActionListener(e -> promptDuplicateBoard());
        archiveBoardButton.addActionListener(e -> toggleArchiveBoard());
    }

    public void setProject(ProjectDto project) {
        this.currentProject = project;
        columnsCanvas.removeAll();
        columnsCanvas.revalidate();
        columnsCanvas.repaint();
        if (project == null) {
            suppressingEvents = true;
            boardCombo.setModel(new DefaultComboBoxModel<>());
            suppressingEvents = false;
            return;
        }
        loadBoards(project.id(), null);
    }

    private void loadBoards(Long projectId, Long preferredBoardId) {
        runAsync(
                () -> boardApiClient.listBoards(accessToken, projectId, false),
                boards -> {
                    suppressingEvents = true;
                    boardCombo.setModel(new DefaultComboBoxModel<>(boards.toArray(BoardDto[]::new)));
                    if (preferredBoardId != null) {
                        for (int i = 0; i < boards.size(); i++) {
                            if (boards.get(i).id().equals(preferredBoardId)) {
                                boardCombo.setSelectedIndex(i);
                                break;
                            }
                        }
                    }
                    suppressingEvents = false;
                    renderSelectedBoard();
                    statusUpdater.accept("Loaded " + boards.size() + " board(s).");
                }
        );
    }

    private void renderSelectedBoard() {
        columnsCanvas.removeAll();
        BoardDto board = (BoardDto) boardCombo.getSelectedItem();
        if (board == null) {
            JLabel empty = new JLabel("No active boards for this project. Click '+ Board' to create one.");
            empty.setBorder(BorderFactory.createEmptyBorder(24, 16, 16, 16));
            columnsCanvas.add(empty);
        } else {
            archiveBoardButton.setText(board.archived() ? "Restore Board" : "Archive Board");
            for (BoardColumnDto col : board.columns()) {
                columnsCanvas.add(createColumnCard(board, col));
                columnsCanvas.add(Box.createHorizontalStrut(10));
            }
        }
        columnsCanvas.revalidate();
        columnsCanvas.repaint();
    }

    private JPanel createColumnCard(BoardDto board, BoardColumnDto col) {
        JPanel card = new JPanel(new BorderLayout(6, 8));
        card.setPreferredSize(new Dimension(230, 380));
        card.setMaximumSize(new Dimension(230, Integer.MAX_VALUE));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(parseColor(col.colorHex()), 2),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));

        JPanel header = new JPanel(new BorderLayout(4, 2));
        JLabel nameLabel = new JLabel(col.name());
        nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 13f));
        String wipText = col.wipLimit() == null
                ? col.taskCount() + " tasks"
                : col.taskCount() + " / " + col.wipLimit() + " WIP";
        JLabel counterLabel = new JLabel(wipText);
        counterLabel.setFont(counterLabel.getFont().deriveFont(11f));

        header.add(nameLabel, BorderLayout.NORTH);
        header.add(counterLabel, BorderLayout.SOUTH);

        JButton wipButton = new JButton("Set WIP Limit");
        wipButton.addActionListener(e -> promptUpdateColumnWip(board, col));

        card.add(header, BorderLayout.NORTH);
        card.add(new JLabel("<html><i>Status: " + col.statusCode() + "</i></html>"), BorderLayout.CENTER);
        card.add(wipButton, BorderLayout.SOUTH);
        return card;
    }

    private void promptCreateBoard() {
        if (currentProject == null) {
            errorUpdater.accept("Select a project first.");
            return;
        }
        String name = JOptionPane.showInputDialog(this, "Board Name:", "New Board", JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) {
            return;
        }
        runAsync(
                () -> boardApiClient.createBoard(accessToken, currentProject.id(),
                        new CreateBoardRequest(name.trim(), null, false)),
                created -> loadBoards(currentProject.id(), created.id())
        );
    }

    private void promptDuplicateBoard() {
        BoardDto selected = (BoardDto) boardCombo.getSelectedItem();
        if (currentProject == null || selected == null) {
            errorUpdater.accept("Select a board to duplicate.");
            return;
        }
        String name = JOptionPane.showInputDialog(this, "New Board Name:", selected.name() + " Copy");
        if (name == null || name.isBlank()) {
            return;
        }
        runAsync(
                () -> boardApiClient.duplicateBoard(accessToken, selected.id(), new DuplicateBoardRequest(name.trim())),
                created -> loadBoards(currentProject.id(), created.id())
        );
    }

    private void toggleArchiveBoard() {
        BoardDto selected = (BoardDto) boardCombo.getSelectedItem();
        if (currentProject == null || selected == null) {
            errorUpdater.accept("Select a board first.");
            return;
        }
        runAsync(
                () -> boardApiClient.setArchived(accessToken, selected.id(), !selected.archived()),
                updated -> loadBoards(currentProject.id(), null)
        );
    }

    private void promptUpdateColumnWip(BoardDto board, BoardColumnDto col) {
        String current = col.wipLimit() == null ? "" : String.valueOf(col.wipLimit());
        String input = JOptionPane.showInputDialog(this, "WIP Limit for '" + col.name() + "' (blank = unlimited):", current);
        if (input == null) {
            return;
        }
        Integer newLimit;
        try {
            newLimit = input.isBlank() ? null : Integer.parseInt(input.trim());
        } catch (NumberFormatException ex) {
            errorUpdater.accept("WIP limit must be a positive integer.");
            return;
        }
        runAsync(
                () -> boardApiClient.updateColumn(accessToken, board.id(), col.id(),
                        new UpdateBoardColumnRequest(col.name(), newLimit, col.version())),
                updated -> loadBoards(currentProject.id(), board.id())
        );
    }

    private Color parseColor(String hex) {
        try {
            return Color.decode(hex);
        } catch (Exception ignored) {
            return new Color(100, 116, 139);
        }
    }

    private <T> void runAsync(Supplier<T> task, Consumer<T> onSuccess) {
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
                    errorUpdater.accept("Operation interrupted.");
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    errorUpdater.accept(cause != null && cause.getMessage() != null
                            ? cause.getMessage()
                            : "Board operation failed");
                }
            }
        };
        worker.execute();
    }
}
