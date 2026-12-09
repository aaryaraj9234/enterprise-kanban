package com.kanban.server.service;

import com.kanban.common.dto.AnalyticsOverviewDto;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.WorkflowStatusCategory;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes real-time DB-backed KPIs and status/priority/workload breakdowns per project.
 */
@Service
public class AnalyticsService {

    private final TaskRepository taskRepository;
    private final DependencyEngine dependencyEngine;
    private final KanbanPermissionEvaluator permissionEvaluator;

    public AnalyticsService(
            TaskRepository taskRepository,
            DependencyEngine dependencyEngine,
            KanbanPermissionEvaluator permissionEvaluator
    ) {
        this.taskRepository = taskRepository;
        this.dependencyEngine = dependencyEngine;
        this.permissionEvaluator = permissionEvaluator;
    }

    @Transactional(readOnly = true)
    public AnalyticsOverviewDto getProjectOverview(
            Long userId,
            Long projectId,
            LocalDate fromDueDate,
            LocalDate toDueDate
    ) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);

        List<TaskEntity> tasks = taskRepository.findAllByProjectIdAndArchivedFalseOrderByIdAsc(projectId)
                .stream()
                .filter(t -> inDateRange(t.getDueDate(), fromDueDate, toDueDate))
                .toList();

        long total = tasks.size();
        long completed = 0;
        long overdue = 0;
        long blocked = 0;
        BigDecimal estHours = BigDecimal.ZERO;
        BigDecimal actHours = BigDecimal.ZERO;
        Map<String, Long> byStatus = new LinkedHashMap<>();
        Map<String, Long> byPriority = new LinkedHashMap<>();
        Map<String, Long> workload = new LinkedHashMap<>();

        LocalDate today = LocalDate.now();
        for (TaskEntity t : tasks) {
            boolean done = t.getStatus().isTerminal() || t.getStatus().getCategory() == WorkflowStatusCategory.DONE;
            if (done) {
                completed++;
            } else if (t.getDueDate() != null && t.getDueDate().isBefore(today)) {
                overdue++;
            }
            if (dependencyEngine.isTaskCurrentlyBlocked(t)) {
                blocked++;
            }
            if (t.getEstimatedHours() != null) {
                estHours = estHours.add(t.getEstimatedHours());
            }
            if (t.getActualHours() != null) {
                actHours = actHours.add(t.getActualHours());
            }
            byStatus.merge(t.getStatus().getName(), 1L, Long::sum);
            byPriority.merge(t.getPriority().name(), 1L, Long::sum);

            if (t.getAssignees().isEmpty()) {
                workload.merge("Unassigned", 1L, Long::sum);
            } else {
                for (UserEntity assignee : t.getAssignees()) {
                    workload.merge(assignee.getUsername(), 1L, Long::sum);
                }
            }
        }

        double completionRate = total == 0 ? 0.0 : Math.round((completed * 1000.0) / total) / 10.0;
        return new AnalyticsOverviewDto(
                projectId,
                total,
                completed,
                overdue,
                blocked,
                completionRate,
                estHours,
                actHours,
                byStatus,
                byPriority,
                workload
        );
    }

    private boolean inDateRange(LocalDate dueDate, LocalDate from, LocalDate to) {
        if (from == null && to == null) {
            return true;
        }
        if (dueDate == null) {
            return false;
        }
        if (from != null && dueDate.isBefore(from)) {
            return false;
        }
        return to == null || !dueDate.isAfter(to);
    }
}
