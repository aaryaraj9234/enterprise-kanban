package com.kanban.client.view;

import com.kanban.client.api.CollaborationApiClient;
import com.kanban.client.api.SearchAndExportApiClient;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Custom Graphics2D Timeline / Gantt view plotting task spans, milestones, and dependency connectors.
 */
public class TimelineGanttPanel extends JPanel {

    private static final int LEFT_LABEL_WIDTH = 240;
    private static final int HEADER_HEIGHT = 36;
    private static final int ROW_HEIGHT = 34;
    private static final int DAY_WIDTH = 34;

    private final SearchAndExportApiClient searchAndExportApiClient;
    private final CollaborationApiClient collaborationApiClient;
    private final String accessToken;
    private final Consumer<String> onError;

    private final JLabel statusInfoLabel = new JLabel("Select a project to view timeline.");
    private final JButton refreshButton = new JButton("Refresh Timeline");
    private final GanttCanvas canvas = new GanttCanvas();

    private ProjectDto currentProject;
    private Consumer<TaskDto> onTaskSelected;

    public TimelineGanttPanel(
            SearchAndExportApiClient searchAndExportApiClient,
            String accessToken,
            Consumer<String> onError
    ) {
        this(searchAndExportApiClient, null, accessToken, onError);
    }

    public TimelineGanttPanel(
            SearchAndExportApiClient searchAndExportApiClient,
            CollaborationApiClient collaborationApiClient,
            String accessToken,
            Consumer<String> onError
    ) {
        this.searchAndExportApiClient = searchAndExportApiClient;
        this.collaborationApiClient = collaborationApiClient;
        this.accessToken = accessToken;
        this.onError = onError;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        JPanel header = new JPanel(new BorderLayout());
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        controls.add(refreshButton);
        header.add(statusInfoLabel, BorderLayout.WEST);
        header.add(controls, BorderLayout.EAST);

        canvas.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        canvas.setToolTipText("Click any scheduled task row to inspect details");
        canvas.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                TaskDto clicked = canvas.taskAtPoint(e.getY());
                if (clicked != null && onTaskSelected != null) {
                    onTaskSelected.accept(clicked);
                }
            }
        });

        add(header, BorderLayout.NORTH);
        add(new JScrollPane(canvas), BorderLayout.CENTER);

        refreshButton.addActionListener(e -> reload());
    }

    public void setOnTaskSelected(Consumer<TaskDto> onTaskSelected) {
        this.onTaskSelected = onTaskSelected;
    }

    public void setProject(ProjectDto project) {
        this.currentProject = project;
        reload();
    }

    public void reload() {
        if (currentProject == null) {
            canvas.setData(List.of(), List.of());
            statusInfoLabel.setText("Select a project to view timeline.");
            return;
        }
        Long projectId = currentProject.id();
        refreshButton.setEnabled(false);
        new SwingWorker<GanttSnapshot, Void>() {
            @Override
            protected GanttSnapshot doInBackground() {
                PagedTaskResponse response = searchAndExportApiClient.searchProjectTasks(
                        accessToken, projectId, null, null, 0, 200);
                List<TaskDto> scheduled = new ArrayList<>();
                if (response.content() != null) {
                    for (TaskDto task : response.content()) {
                        if (task.startDate() != null || task.dueDate() != null) {
                            scheduled.add(task);
                        }
                    }
                }
                List<TaskDependencyDto> deps = collaborationApiClient != null
                        ? collaborationApiClient.listProjectDependencies(accessToken, projectId)
                        : List.of();
                return new GanttSnapshot(scheduled, deps);
            }

            @Override
            protected void done() {
                refreshButton.setEnabled(true);
                try {
                    GanttSnapshot snapshot = get();
                    canvas.setData(snapshot.tasks(), snapshot.dependencies());
                    statusInfoLabel.setText(snapshot.tasks().size() + " scheduled task(s), "
                            + snapshot.dependencies().size() + " dependency link(s) in " + currentProject.name());
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to load timeline: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private record GanttSnapshot(List<TaskDto> tasks, List<TaskDependencyDto> dependencies) {
    }

    private static final class GanttCanvas extends JPanel {
        private List<TaskDto> tasks = List.of();
        private List<TaskDependencyDto> dependencies = List.of();
        private LocalDate rangeStart = LocalDate.now().minusDays(2);
        private int totalDays = 18;

        void setData(List<TaskDto> tasks, List<TaskDependencyDto> dependencies) {
            this.tasks = tasks != null ? tasks : List.of();
            this.dependencies = dependencies != null ? dependencies : List.of();
            computeRange();
            revalidate();
            repaint();
        }

        TaskDto taskAtPoint(int y) {
            if (y < HEADER_HEIGHT || tasks.isEmpty()) {
                return null;
            }
            int row = (y - HEADER_HEIGHT) / ROW_HEIGHT;
            return (row >= 0 && row < tasks.size()) ? tasks.get(row) : null;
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

                Map<Long, Rectangle> barBounds = new HashMap<>();

                // Task rows & Gantt bars / milestone diamonds
                for (int i = 0; i < tasks.size(); i++) {
                    TaskDto task = tasks.get(i);
                    int y = HEADER_HEIGHT + i * ROW_HEIGHT;

                    if (i % 2 == 1) {
                        g2.setColor(new Color(128, 128, 128, 18));
                        g2.fillRect(0, y, width, ROW_HEIGHT);
                    }
                    g2.setColor(new Color(140, 148, 162, 55));
                    g2.drawLine(0, y + ROW_HEIGHT, width, y + ROW_HEIGHT);

                    String prefix = task.taskType() == TaskType.MILESTONE ? "[M] " : "";
                    String label = prefix + task.taskKey() + " " + task.title();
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

                    if (task.taskType() == TaskType.MILESTONE) {
                        int endOffset = Math.max(0, (int) ChronoUnit.DAYS.between(rangeStart, end));
                        int cx = LEFT_LABEL_WIDTH + endOffset * DAY_WIDTH + DAY_WIDTH / 2;
                        int cy = y + ROW_HEIGHT / 2;
                        int r = 10;
                        Polygon diamond = new Polygon(
                                new int[]{cx, cx + r, cx, cx - r},
                                new int[]{cy - r, cy, cy + r, cy},
                                4
                        );
                        g2.setColor(task.blocked() ? new Color(185, 45, 45) : new Color(217, 119, 6));
                        g2.fillPolygon(diamond);
                        g2.setColor(Color.WHITE);
                        g2.drawPolygon(diamond);
                        barBounds.put(task.id(), new Rectangle(cx - r, cy - r, r * 2, r * 2));
                    } else {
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
                        barBounds.put(task.id(), new Rectangle(barX, barY, barW, barH));
                    }
                }

                // Draw dependency connector arrows between scheduled tasks
                for (TaskDependencyDto dep : dependencies) {
                    Rectangle fromRect = barBounds.get(dep.predecessorTaskId());
                    Rectangle toRect = barBounds.get(dep.successorTaskId());
                    if (fromRect == null || toRect == null) {
                        continue;
                    }
                    int x1 = fromRect.x + fromRect.width;
                    int y1 = fromRect.y + fromRect.height / 2;
                    int x2 = toRect.x;
                    int y2 = toRect.y + toRect.height / 2;
                    int midX = (x1 + x2) / 2;

                    g2.setColor(dep.currentlyBlocking() ? new Color(220, 38, 38, 210) : new Color(100, 116, 139, 180));
                    g2.setStroke(new BasicStroke(1.6f));
                    g2.drawLine(x1, y1, midX, y1);
                    g2.drawLine(midX, y1, midX, y2);
                    g2.drawLine(midX, y2, x2, y2);

                    int dir = x2 >= midX ? -5 : 5;
                    Polygon arrow = new Polygon(
                            new int[]{x2, x2 + dir, x2 + dir},
                            new int[]{y2, y2 - 4, y2 + 4},
                            3
                    );
                    g2.fillPolygon(arrow);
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
