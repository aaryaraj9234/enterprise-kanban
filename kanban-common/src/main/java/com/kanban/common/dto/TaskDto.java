package com.kanban.common.dto;

import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Complete task representation including assignees, watchers, labels, and completion progress.
 */
public record TaskDto(
        Long id,
        String taskKey,
        Long projectId,
        Long boardId,
        Long columnId,
        Long statusId,
        String statusCode,
        String statusName,
        Long parentTaskId,
        String title,
        String description,
        TaskType taskType,
        TaskPriority priority,
        LocalDate startDate,
        LocalDate dueDate,
        BigDecimal estimatedHours,
        BigDecimal actualHours,
        int positionIndex,
        String recurrenceCron,
        String customFieldsJson,
        boolean archived,
        Long createdBy,
        Long updatedBy,
        Long version,
        Instant createdAt,
        Instant updatedAt,
        List<Long> assigneeIds,
        List<Long> watcherIds,
        List<LabelDto> labels,
        int subtaskCount,
        int completedSubtaskCount,
        int checklistItemCount,
        int completedChecklistItemCount,
        int completionPercent,
        boolean blocked
) {
}
