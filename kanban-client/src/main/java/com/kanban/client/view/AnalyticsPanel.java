package com.kanban.client.view;

import com.kanban.common.dto.AnalyticsOverviewDto;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.data.category.DefaultCategoryDataset;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * JFreeChart-powered project analytics panel displaying KPIs, date-range filtering, and status/priority charts.
 */
public class AnalyticsPanel extends JPanel {

    private final JLabel kpiLabel = new JLabel("Select a project to view analytics.");
    private final JPanel chartsContainer = new JPanel(new GridLayout(2, 2, 12, 12));
    private final JTextField fromField = new JTextField(10);
    private final JTextField toField = new JTextField(10);
    private final JButton applyRangeButton = new JButton("Apply Range");
    private final JButton clearRangeButton = new JButton("Reset");

    private BiConsumer<LocalDate, LocalDate> onRangeChanged;
    private Consumer<String> onError;

    public AnalyticsPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        kpiLabel.setFont(kpiLabel.getFont().deriveFont(Font.BOLD, 13f));

        JPanel top = new JPanel(new BorderLayout(8, 4));
        JPanel filterBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        filterBar.add(new JLabel("From (YYYY-MM-DD):"));
        filterBar.add(fromField);
        filterBar.add(new JLabel("To:"));
        filterBar.add(toField);
        filterBar.add(applyRangeButton);
        filterBar.add(clearRangeButton);

        top.add(kpiLabel, BorderLayout.WEST);
        top.add(filterBar, BorderLayout.EAST);

        add(top, BorderLayout.NORTH);
        add(chartsContainer, BorderLayout.CENTER);

        applyRangeButton.addActionListener(e -> triggerRangeReload());
        clearRangeButton.addActionListener(e -> {
            fromField.setText("");
            toField.setText("");
            triggerRangeReload();
        });
    }

    public void setRangeListener(BiConsumer<LocalDate, LocalDate> onRangeChanged, Consumer<String> onError) {
        this.onRangeChanged = onRangeChanged;
        this.onError = onError;
    }

    public LocalDate getFromDateOrNull() {
        return fromField.getText().isBlank() ? null : LocalDate.parse(fromField.getText().trim());
    }

    public LocalDate getToDateOrNull() {
        return toField.getText().isBlank() ? null : LocalDate.parse(toField.getText().trim());
    }

    private void triggerRangeReload() {
        try {
            LocalDate from = getFromDateOrNull();
            LocalDate to = getToDateOrNull();
            if (onRangeChanged != null) {
                onRangeChanged.accept(from, to);
            }
        } catch (Exception ex) {
            if (onError != null) {
                onError.accept("Invalid date range format (use YYYY-MM-DD).");
            }
        }
    }

    public void render(AnalyticsOverviewDto overview) {
        chartsContainer.removeAll();
        if (overview == null) {
            kpiLabel.setText("No analytics available.");
            chartsContainer.revalidate();
            chartsContainer.repaint();
            return;
        }

        kpiLabel.setText(String.format(
                "Total: %d | Completed: %d (%.1f%%) | Overdue: %d | Blocked: %d | Est: %s h | Actual: %s h",
                overview.totalTasks(),
                overview.completedTasks(),
                overview.completionRatePercent(),
                overview.overdueTasks(),
                overview.blockedTasks(),
                overview.totalEstimatedHours(),
                overview.totalActualHours()
        ));

        DefaultCategoryDataset statusDs = new DefaultCategoryDataset();
        overview.tasksByStatus().forEach((status, count) -> statusDs.addValue(count, "Tasks", status));
        JFreeChart statusChart = ChartFactory.createBarChart("Tasks by Status", "Status", "Count", statusDs);

        DefaultCategoryDataset prioDs = new DefaultCategoryDataset();
        overview.tasksByPriority().forEach((prio, count) -> prioDs.addValue(count, "Tasks", prio));
        JFreeChart prioChart = ChartFactory.createBarChart("Tasks by Priority", "Priority", "Count", prioDs);

        DefaultCategoryDataset workloadDs = new DefaultCategoryDataset();
        if (overview.workloadByMember() != null) {
            overview.workloadByMember().forEach((member, count) -> workloadDs.addValue(count, "Tasks", member));
        }
        JFreeChart workloadChart = ChartFactory.createBarChart("Workload by Member", "Member", "Tasks", workloadDs);

        DefaultCategoryDataset hoursDs = new DefaultCategoryDataset();
        hoursDs.addValue(overview.totalEstimatedHours() != null ? overview.totalEstimatedHours() : 0, "Hours", "Estimated");
        hoursDs.addValue(overview.totalActualHours() != null ? overview.totalActualHours() : 0, "Hours", "Actual");
        JFreeChart hoursChart = ChartFactory.createBarChart("Estimated vs Actual Hours", "Category", "Hours", hoursDs);

        chartsContainer.add(new ChartPanel(statusChart));
        chartsContainer.add(new ChartPanel(prioChart));
        chartsContainer.add(new ChartPanel(workloadChart));
        chartsContainer.add(new ChartPanel(hoursChart));
        chartsContainer.revalidate();
        chartsContainer.repaint();
    }
}
