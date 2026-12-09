package com.kanban.common.dto;

import com.kanban.common.enums.TaskPriority;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Bulk operation request applied across multiple task IDs within a project.
 */
public record BulkTaskActionRequest(
        @NotEmpty(message = "At least one task ID is required")
        List<Long> taskIds,

        @NotNull(message = "Bulk action is required")
        Action action,

        TaskPriority priority,

        Long targetColumnId,

        Long assigneeId
) {
    public enum Action {
        ARCHIVE,
        RESTORE,
        SET_PRIORITY,
        ASSIGN,
        MOVE
    }
}
