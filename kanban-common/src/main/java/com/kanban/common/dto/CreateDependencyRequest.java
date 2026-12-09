package com.kanban.common.dto;

import com.kanban.common.enums.DependencyType;
import jakarta.validation.constraints.NotNull;

/**
 * Request to create a dependency between a predecessor task and a successor task.
 */
public record CreateDependencyRequest(
        @NotNull(message = "Predecessor task ID is required")
        Long predecessorTaskId,

        @NotNull(message = "Successor task ID is required")
        Long successorTaskId,

        @NotNull(message = "Dependency type is required")
        DependencyType dependencyType
) {
}
