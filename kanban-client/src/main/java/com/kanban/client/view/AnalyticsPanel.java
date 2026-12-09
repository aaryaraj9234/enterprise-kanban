package com.kanban.client.view;

import com.kanban.common.dto.AnalyticsOverviewDto;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.data.category.DefaultCategoryDataset;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;

/**
 * JFreeChart-powered project analytics panel displaying KPIs and status/priority charts.
 */
public class AnalyticsPanel extends JPanel {

    private final JLabel kpiLabel = new JLabel("Select a project to view analytics.");
    private final JPanel chartsContainer = new JPanel(new GridLayout(1, 2, 12, 12));

    public AnalyticsPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        kpiLabel.setFont(kpiLabel.getFont().deriveFont(Font.BOLD, 13f));
        add(kpiLabel, BorderLayout.NORTH);
        add(chartsContainer, BorderLayout.CENTER);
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

        chartsContainer.add(new ChartPanel(statusChart));
        chartsContainer.add(new ChartPanel(prioChart));
        chartsContainer.revalidate();
        chartsContainer.repaint();
    }
}
