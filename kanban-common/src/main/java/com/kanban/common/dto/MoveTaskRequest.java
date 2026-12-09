package com.kanban.common.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Request to move a task across board columns or reorder it within a column.
 */
public record MoveTaskRequest(
        @NotNull(message = "Target column ID is required")
        Long targetColumnId,

        @Min(value = 0, message = "Target position must be non-negative")
        Integer targetPositionIndex,

        Long version
) {
}
