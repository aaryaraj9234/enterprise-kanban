package com.kanban.common.dto;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Project-level KPIs and status/priority/workload aggregations for analytics dashboards.
 */
public record AnalyticsOverviewDto(
        Long projectId,
        long totalTasks,
        long completedTasks,
        long overdueTasks,
        long blockedTasks,
        double completionRatePercent,
        BigDecimal totalEstimatedHours,
        BigDecimal totalActualHours,
        Map<String, Long> tasksByStatus,
        Map<String, Long> tasksByPriority,
        Map<String, Long> workloadByMember
) {
}
