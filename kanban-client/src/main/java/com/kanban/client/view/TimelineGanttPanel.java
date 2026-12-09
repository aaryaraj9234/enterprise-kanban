package com.kanban.client.view;

import com.kanban.client.api.SearchAndExportApiClient;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.enums.TaskPriority;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Custom Graphics2D Timeline / Gantt view plotting task schedule spans across calendar days.
 */
public class TimelineGanttPanel extends JPanel {

    private static final int LEFT_LABEL_WIDTH = 240;
    private static final int HEADER_HEIGHT = 36;
    private static final int ROW_HEIGHT = 34;
    private static final int DAY_WIDTH = 34;

    private final SearchAndExportApiClient searchAndExportApiClient;
    private final String accessToken;
    private final Consumer<String> onError;

    private final JLabel statusInfoLabel = new JLabel("Select a project to view timeline.");
    private final JButton refreshButton = new JButton("Refresh Timeline");
    private final GanttCanvas canvas = new GanttCanvas();

    private ProjectDto currentProject;

    public TimelineGanttPanel(
            SearchAndExportApiClient searchAndExportApiClient,
            String accessToken,
            Consumer<String> onError
    ) {
        this.searchAndExportApiClient = searchAndExportApiClient;
        this.accessToken = accessToken;
        this.onError = onError;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        JPanel header = new JPanel(new BorderLayout());
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        controls.add(refreshButton);
        header.add(statusInfoLabel, BorderLayout.WEST);
        header.add(controls, BorderLayout.EAST);

        add(header, BorderLayout.NORTH);
        add(new JScrollPane(canvas), BorderLayout.CENTER);

        refreshButton.addActionListener(e -> reload());
    }

    public void setProject(ProjectDto project) {
        this.currentProject = project;
        reload();
    }

    public void reload() {
        if (currentProject == null) {
            canvas.setTasks(List.of());
            statusInfoLabel.setText("Select a project to view timeline.");
            return;
        }
        Long projectId = currentProject.id();
        refreshButton.setEnabled(false);
        new SwingWorker<PagedTaskResponse, Void>() {
            @Override
            protected PagedTaskResponse doInBackground() {
                return searchAndExportApiClient.searchProjectTasks(accessToken, projectId, null, null, 0, 200);
            }

            @Override
            protected void done() {
                refreshButton.setEnabled(true);
                try {
                    PagedTaskResponse response = get();
                    List<TaskDto> scheduled = new ArrayList<>();
                    if (response.content() != null) {
                        for (TaskDto task : response.content()) {
                            if (task.startDate() != null || task.dueDate() != null) {
                                scheduled.add(task);
                            }
                        }
                    }
                    canvas.setTasks(scheduled);
                    statusInfoLabel.setText(scheduled.size() + " scheduled task(s) in " + currentProject.name());
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to load timeline: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private static final class GanttCanvas extends JPanel {
        private List<TaskDto> tasks = List.of();
        private LocalDate rangeStart = LocalDate.now().minusDays(2);
        private int totalDays = 18;

        void setTasks(List<TaskDto> tasks) {
            this.tasks = tasks != null ? tasks : List.of();
            computeRange();
            revalidate();
            repaint();
        }

        private void computeRange() {
            LocalDate today = LocalDate.now();
            if (tasks.isEmpty()) {
                rangeStart = today.minusDays(2);
                totalDays = 18;
                return;
            }
            LocalDate min = today;
            LocalDate max = today.plusDays(14);
            for (TaskDto task : tasks) {
                LocalDate start = effectiveStart(task);
                LocalDate end = effectiveEnd(task);
                if (start.isBefore(min)) {
                    min = start;
                }
                if (end.isAfter(max)) {
                    max = end;
                }
            }
            rangeStart = min.minusDays(1);
            totalDays = Math.max(14, (int) ChronoUnit.DAYS.between(rangeStart, max) + 3);
        }

        private LocalDate effectiveStart(TaskDto task) {
            if (task.startDate() != null) {
                return task.startDate();
            }
            return task.dueDate() != null ? task.dueDate().minusDays(2) : LocalDate.now();
        }

        private LocalDate effectiveEnd(TaskDto task) {
            if (task.dueDate() != null) {
                return task.dueDate();
            }
            return effectiveStart(task).plusDays(2);
        }

        @Override
        public Dimension getPreferredSize() {
            int width = LEFT_LABEL_WIDTH + totalDays * DAY_WIDTH + 24;
            int height = Math.max(240, HEADER_HEIGHT + Math.max(1, tasks.size()) * ROW_HEIGHT + 24);
            return new Dimension(width, height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int width = getWidth();
                int height = getHeight();

                g2.setColor(getBackground());
                g2.fillRect(0, 0, width, height);

                if (tasks.isEmpty()) {
                    g2.setColor(getForeground());
                    g2.drawString("No tasks with startDate or dueDate in this project.", 24, 48);
                    return;
                }

                // Header row
                g2.setColor(new Color(45, 52, 66, 35));
                g2.fillRect(0, 0, width, HEADER_HEIGHT);
                g2.setColor(getForeground());
                g2.setFont(getFont().deriveFont(Font.BOLD, 12f));
                g2.drawString("Task", 12, 22);

                LocalDate today = LocalDate.now();
                for (int d = 0; d < totalDays; d++) {
                    int x = LEFT_LABEL_WIDTH + d * DAY_WIDTH;
                    LocalDate day = rangeStart.plusDays(d);
                    g2.setColor(new Color(140, 148, 162, 65));
                    g2.drawLine(x, 0, x, height);
                    g2.setColor(day.equals(today) ? new Color(220, 68, 55) : getForeground());
                    g2.setFont(getFont().deriveFont(Font.PLAIN, 10f));
                    g2.drawString(day.getMonthValue() + "/" + day.getDayOfMonth(), x + 4, 22);
                }

                // Task rows & Gantt bars
                for (int i = 0; i < tasks.size(); i++) {
                    TaskDto task = tasks.get(i);
                    int y = HEADER_HEIGHT + i * ROW_HEIGHT;

                    if (i % 2 == 1) {
                        g2.setColor(new Color(128, 128, 128, 18));
                        g2.fillRect(0, y, width, ROW_HEIGHT);
                    }
                    g2.setColor(new Color(140, 148, 162, 55));
                    g2.drawLine(0, y + ROW_HEIGHT, width, y + ROW_HEIGHT);

                    String label = task.taskKey() + " " + task.title();
                    if (label.length() > 30) {
                        label = label.substring(0, 27) + "...";
                    }
                    g2.setColor(getForeground());
                    g2.setFont(getFont().deriveFont(Font.PLAIN, 12f));
                    g2.drawString(label, 12, y + 21);

                    LocalDate start = effectiveStart(task);
                    LocalDate end = effectiveEnd(task);
                    if (end.isBefore(start)) {
                        end = start;
                    }
                    int startOffset = Math.max(0, (int) ChronoUnit.DAYS.between(rangeStart, start));
                    int spanDays = Math.max(1, (int) ChronoUnit.DAYS.between(start, end) + 1);
                    int barX = LEFT_LABEL_WIDTH + startOffset * DAY_WIDTH + 2;
                    int barW = Math.max(DAY_WIDTH - 4, spanDays * DAY_WIDTH - 4);
                    int barY = y + 6;
                    int barH = ROW_HEIGHT - 12;

                    g2.setColor(barColor(task.priority(), task.blocked()));
                    g2.fillRoundRect(barX, barY, barW, barH, 8, 8);

                    if (task.blocked()) {
                        g2.setColor(new Color(180, 24, 24));
                        g2.setStroke(new BasicStroke(2f));
                        g2.drawRoundRect(barX, barY, barW, barH, 8, 8);
                    }

                    g2.setColor(Color.WHITE);
                    g2.setFont(getFont().deriveFont(Font.BOLD, 10f));
                    String barText = task.blocked()
                            ? "[BLOCKED] " + task.completionPercent() + "%"
                            : task.completionPercent() + "%";
                    g2.drawString(barText, barX + 6, barY + 15);
                }
            } finally {
                g2.dispose();
            }
        }

        private Color barColor(TaskPriority priority, boolean blocked) {
            if (blocked) {
                return new Color(185, 45, 45);
            }
            if (priority == null) {
                return new Color(59, 130, 246);
            }
            return switch (priority) {
                case CRITICAL -> new Color(220, 38, 38);
                case HIGH -> new Color(234, 88, 12);
                case MEDIUM -> new Color(37, 99, 235);
                case LOW -> new Color(16, 185, 129);
            };
        }
    }
}
