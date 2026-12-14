package com.kanban.client.view;

import com.kanban.client.api.SearchAndExportApiClient;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.enums.TaskPriority;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Calendar view supporting Month, Week, and Day schedule plotting by task due dates.
 */
public class CalendarViewPanel extends JPanel {

    public enum CalendarMode {
        MONTH, WEEK, DAY
    }

    private static final String[] WEEKDAYS = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    private final SearchAndExportApiClient searchAndExportApiClient;
    private final String accessToken;
    private final Consumer<String> onError;

    private final JLabel monthTitleLabel = new JLabel("", SwingConstants.CENTER);
    private final JComboBox<CalendarMode> modeCombo = new JComboBox<>(CalendarMode.values());
    private final JButton prevButton = new JButton("< Prev");
    private final JButton todayButton = new JButton("Today");
    private final JButton nextButton = new JButton("Next >");
    private final JButton refreshButton = new JButton("Refresh");
    private final JPanel weekdayHeader = new JPanel(new GridLayout(1, 7, 4, 4));
    private final JPanel calendarGrid = new JPanel(new GridLayout(0, 7, 4, 4));

    private LocalDate focusDate = LocalDate.now();
    private ProjectDto currentProject;
    private List<TaskDto> cachedTasks = List.of();
    private Consumer<TaskDto> onTaskSelected;

    public CalendarViewPanel(
            SearchAndExportApiClient searchAndExportApiClient,
            String accessToken,
            Consumer<String> onError
    ) {
        this.searchAndExportApiClient = searchAndExportApiClient;
        this.accessToken = accessToken;
        this.onError = onError;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        monthTitleLabel.setFont(monthTitleLabel.getFont().deriveFont(Font.BOLD, 15f));

        add(buildHeader(), BorderLayout.NORTH);
        add(buildBody(), BorderLayout.CENTER);
        wireActions();
        renderGrid();
    }

    public void setOnTaskSelected(Consumer<TaskDto> onTaskSelected) {
        this.onTaskSelected = onTaskSelected;
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(8, 4));
        JPanel nav = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        nav.add(prevButton);
        nav.add(todayButton);
        nav.add(nextButton);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.add(new JLabel("Mode:"));
        right.add(modeCombo);
        right.add(refreshButton);

        header.add(nav, BorderLayout.WEST);
        header.add(monthTitleLabel, BorderLayout.CENTER);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private JPanel buildBody() {
        JPanel body = new JPanel(new BorderLayout(4, 4));
        for (String day : WEEKDAYS) {
            JLabel lbl = new JLabel(day, SwingConstants.CENTER);
            lbl.setFont(lbl.getFont().deriveFont(Font.BOLD, 12f));
            lbl.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
            weekdayHeader.add(lbl);
        }
        body.add(weekdayHeader, BorderLayout.NORTH);
        body.add(new JScrollPane(calendarGrid), BorderLayout.CENTER);
        return body;
    }

    private void wireActions() {
        prevButton.addActionListener(e -> shiftRange(-1));
        nextButton.addActionListener(e -> shiftRange(1));
        todayButton.addActionListener(e -> {
            focusDate = LocalDate.now();
            renderGrid();
        });
        modeCombo.addActionListener(e -> renderGrid());
        refreshButton.addActionListener(e -> reload());
    }

    private void shiftRange(int delta) {
        CalendarMode mode = (CalendarMode) modeCombo.getSelectedItem();
        if (mode == CalendarMode.DAY) {
            focusDate = focusDate.plusDays(delta);
        } else if (mode == CalendarMode.WEEK) {
            focusDate = focusDate.plusWeeks(delta);
        } else {
            focusDate = focusDate.plusMonths(delta);
        }
        renderGrid();
    }

    public void setProject(ProjectDto project) {
        this.currentProject = project;
        reload();
    }

    public void reload() {
        if (currentProject == null) {
            this.cachedTasks = List.of();
            renderGrid();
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
                    cachedTasks = response.content() != null ? response.content() : List.of();
                    renderGrid();
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to load calendar tasks: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void renderGrid() {
        CalendarMode mode = modeCombo.getSelectedItem() instanceof CalendarMode m ? m : CalendarMode.MONTH;
        calendarGrid.removeAll();

        Map<LocalDate, List<TaskDto>> tasksByDate = new HashMap<>();
        for (TaskDto task : cachedTasks) {
            LocalDate date = task.dueDate() != null ? task.dueDate() : task.startDate();
            if (date != null) {
                tasksByDate.computeIfAbsent(date, ignored -> new ArrayList<>()).add(task);
            }
        }

        LocalDate today = LocalDate.now();
        String projectSuffix = currentProject != null ? " — " + currentProject.name() : "";

        if (mode == CalendarMode.DAY) {
            weekdayHeader.setVisible(false);
            calendarGrid.setLayout(new GridLayout(1, 1, 4, 4));
            monthTitleLabel.setText(focusDate.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                    + ", " + focusDate + projectSuffix);
            calendarGrid.add(createDayCell(focusDate, focusDate.equals(today),
                    tasksByDate.getOrDefault(focusDate, List.of())));
        } else if (mode == CalendarMode.WEEK) {
            weekdayHeader.setVisible(true);
            calendarGrid.setLayout(new GridLayout(1, 7, 4, 4));
            LocalDate weekStart = focusDate.with(DayOfWeek.MONDAY);
            LocalDate weekEnd = weekStart.plusDays(6);
            monthTitleLabel.setText("Week " + weekStart + " .. " + weekEnd + projectSuffix);
            for (int i = 0; i < 7; i++) {
                LocalDate date = weekStart.plusDays(i);
                calendarGrid.add(createDayCell(date, date.equals(today),
                        tasksByDate.getOrDefault(date, List.of())));
            }
        } else {
            weekdayHeader.setVisible(true);
            calendarGrid.setLayout(new GridLayout(0, 7, 4, 4));
            YearMonth month = YearMonth.from(focusDate);
            String monthName = month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
            monthTitleLabel.setText(monthName + " " + month.getYear() + projectSuffix);

            LocalDate firstOfMonth = month.atDay(1);
            int leadingBlanks = firstOfMonth.getDayOfWeek().getValue() - 1;
            int daysInMonth = month.lengthOfMonth();
            int totalCells = ((leadingBlanks + daysInMonth + 6) / 7) * 7;

            for (int i = 0; i < leadingBlanks; i++) {
                calendarGrid.add(createEmptyCell());
            }
            for (int day = 1; day <= daysInMonth; day++) {
                LocalDate date = month.atDay(day);
                calendarGrid.add(createDayCell(date, date.equals(today),
                        tasksByDate.getOrDefault(date, List.of())));
            }
            int trailingBlanks = totalCells - (leadingBlanks + daysInMonth);
            for (int i = 0; i < trailingBlanks; i++) {
                calendarGrid.add(createEmptyCell());
            }
        }

        calendarGrid.revalidate();
        calendarGrid.repaint();
    }

    private JPanel createEmptyCell() {
        JPanel cell = new JPanel();
        cell.setBorder(BorderFactory.createLineBorder(new Color(128, 128, 128, 45)));
        return cell;
    }

    private JPanel createDayCell(LocalDate date, boolean isToday, List<TaskDto> tasks) {
        JPanel cell = new JPanel(new BorderLayout(2, 2));
        Color borderColor = isToday ? new Color(37, 99, 235) : new Color(128, 128, 128, 85);
        cell.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(borderColor, isToday ? 2 : 1),
                BorderFactory.createEmptyBorder(4, 4, 4, 4)
        ));

        JLabel dayLabel = new JLabel(isToday ? date.getDayOfMonth() + " (Today)" : String.valueOf(date.getDayOfMonth()));
        dayLabel.setFont(dayLabel.getFont().deriveFont(isToday ? Font.BOLD : Font.PLAIN, 11f));
        if (isToday) {
            dayLabel.setForeground(new Color(37, 99, 235));
        }

        JPanel listPanel = new JPanel();
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        for (TaskDto task : tasks) {
            listPanel.add(createTaskBadge(task));
        }

        cell.add(dayLabel, BorderLayout.NORTH);
        cell.add(listPanel, BorderLayout.CENTER);
        return cell;
    }

    private JLabel createTaskBadge(TaskDto task) {
        String text = task.taskKey() + " " + task.title();
        if (text.length() > 22) {
            text = text.substring(0, 19) + "...";
        }
        if (task.blocked()) {
            text = "[!] " + text;
        }
        JLabel badge = new JLabel(text);
        badge.setOpaque(true);
        badge.setForeground(Color.WHITE);
        badge.setBackground(badgeColor(task.priority(), task.blocked()));
        badge.setFont(badge.getFont().deriveFont(Font.BOLD, 10f));
        badge.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        badge.setToolTipText(task.taskKey() + ": " + task.title() + " (" + task.priority() + ")");
        badge.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() >= 1 && onTaskSelected != null) {
                    onTaskSelected.accept(task);
                }
            }
        });
        return badge;
    }

    private Color badgeColor(TaskPriority priority, boolean blocked) {
        if (blocked) {
            return new Color(185, 28, 28);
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
