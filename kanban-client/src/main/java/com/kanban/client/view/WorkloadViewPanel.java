package com.kanban.client.view;

import com.kanban.client.api.AnalyticsApiClient;
import com.kanban.client.api.CollaborationApiClient;
import com.kanban.common.dto.AnalyticsOverviewDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.TimeEntryDto;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.data.category.DefaultCategoryDataset;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Team workload distribution and personal timesheet view backed by Analytics and Time Tracking APIs.
 */
public class WorkloadViewPanel extends JPanel {

    private static final int OVERLOAD_THRESHOLD = 5;
    private static final String[] WORKLOAD_COLUMNS = {"Assignee / Member", "Assigned Tasks", "Capacity Status"};
    private static final String[] TIMESHEET_COLUMNS = {"Task Key", "Type", "Minutes", "Running", "Started At", "Note"};

    private final AnalyticsApiClient analyticsApiClient;
    private final CollaborationApiClient collaborationApiClient;
    private final String accessToken;
    private final Consumer<String> onError;

    private final JLabel summaryLabel = new JLabel("Select a project to inspect team workload.");
    private final JButton refreshButton = new JButton("Refresh Workload");
    private final JPanel chartHolder = new JPanel(new BorderLayout());

    private final DefaultTableModel workloadModel = new DefaultTableModel(WORKLOAD_COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final DefaultTableModel timesheetModel = new DefaultTableModel(TIMESHEET_COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    private ProjectDto currentProject;

    public WorkloadViewPanel(
            AnalyticsApiClient analyticsApiClient,
            CollaborationApiClient collaborationApiClient,
            String accessToken,
            Consumer<String> onError
    ) {
        this.analyticsApiClient = analyticsApiClient;
        this.collaborationApiClient = collaborationApiClient;
        this.accessToken = accessToken;
        this.onError = onError;

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        JPanel top = new JPanel(new BorderLayout());
        summaryLabel.setFont(summaryLabel.getFont().deriveFont(Font.BOLD, 13f));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.add(refreshButton);
        top.add(summaryLabel, BorderLayout.WEST);
        top.add(actions, BorderLayout.EAST);

        JTable workloadTable = new JTable(workloadModel);
        workloadTable.setAutoCreateRowSorter(true);
        JPanel topSplit = new JPanel(new GridLayout(1, 2, 10, 10));
        topSplit.add(new JScrollPane(workloadTable));
        topSplit.add(chartHolder);

        JTable timesheetTable = new JTable(timesheetModel);
        timesheetTable.setAutoCreateRowSorter(true);
        JPanel timesheetPanel = new JPanel(new BorderLayout(4, 4));
        JLabel timesheetTitle = new JLabel("My Timesheet Entries");
        timesheetTitle.setFont(timesheetTitle.getFont().deriveFont(Font.BOLD, 12f));
        timesheetPanel.add(timesheetTitle, BorderLayout.NORTH);
        timesheetPanel.add(new JScrollPane(timesheetTable), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topSplit, timesheetPanel);
        split.setResizeWeight(0.6);

        add(top, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);

        refreshButton.addActionListener(e -> reload());
    }

    public void setProject(ProjectDto project) {
        this.currentProject = project;
        reload();
    }

    public void reload() {
        refreshButton.setEnabled(false);
        Long projectId = currentProject != null ? currentProject.id() : null;

        new SwingWorker<WorkloadSnapshot, Void>() {
            @Override
            protected WorkloadSnapshot doInBackground() {
                AnalyticsOverviewDto overview = projectId != null
                        ? analyticsApiClient.getProjectOverview(accessToken, projectId)
                        : null;
                List<TimeEntryDto> timesheet = collaborationApiClient.getMyTimesheet(accessToken);
                return new WorkloadSnapshot(overview, timesheet);
            }

            @Override
            protected void done() {
                refreshButton.setEnabled(true);
                try {
                    WorkloadSnapshot snapshot = get();
                    renderSnapshot(snapshot);
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    onError.accept("Failed to load workload data: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void renderSnapshot(WorkloadSnapshot snapshot) {
        workloadModel.setRowCount(0);
        chartHolder.removeAll();

        AnalyticsOverviewDto overview = snapshot.overview();
        if (overview != null) {
            summaryLabel.setText(String.format(
                    "%s — Est Hours: %s | Actual Hours: %s | Overdue: %d | Blocked: %d",
                    currentProject.name(),
                    overview.totalEstimatedHours(),
                    overview.totalActualHours(),
                    overview.overdueTasks(),
                    overview.blockedTasks()
            ));

            DefaultCategoryDataset dataset = new DefaultCategoryDataset();
            if (overview.workloadByMember() != null) {
                for (Map.Entry<String, Long> entry : overview.workloadByMember().entrySet()) {
                    long count = entry.getValue() != null ? entry.getValue() : 0L;
                    String status = count > OVERLOAD_THRESHOLD ? "OVERLOADED" : "BALANCED";
                    workloadModel.addRow(new Object[]{entry.getKey(), count, status});
                    dataset.addValue(count, "Tasks", entry.getKey());
                }
            }
            JFreeChart chart = ChartFactory.createBarChart("Tasks per Member", "Member", "Tasks", dataset);
            chartHolder.add(new ChartPanel(chart), BorderLayout.CENTER);
        } else {
            summaryLabel.setText("Select a project to inspect team workload.");
        }

        timesheetModel.setRowCount(0);
        if (snapshot.timesheet() != null) {
            for (TimeEntryDto entry : snapshot.timesheet()) {
                timesheetModel.addRow(new Object[]{
                        entry.taskKey(),
                        entry.entryType(),
                        entry.durationMinutes(),
                        entry.running() ? "ACTIVE" : "Done",
                        entry.startedAt() != null ? entry.startedAt().toString() : "",
                        entry.note() != null ? entry.note() : ""
                });
            }
        }

        chartHolder.revalidate();
        chartHolder.repaint();
    }

    private record WorkloadSnapshot(AnalyticsOverviewDto overview, List<TimeEntryDto> timesheet) {
    }
}
