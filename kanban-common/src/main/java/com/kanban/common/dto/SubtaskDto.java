package com.kanban.common.dto;

import java.time.LocalDate;

/**
 * Subtask item nested under a parent task.
 */
public record SubtaskDto(
        Long id,
        Long taskId,
        String title,
        Long assigneeId,
        String assigneeUsername,
        LocalDate dueDate,
        boolean completed,
        int sortOrder,
        Long version
) {
}
