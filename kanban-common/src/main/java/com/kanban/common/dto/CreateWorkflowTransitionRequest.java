package com.kanban.common.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request to define an allowed transition between two workflow statuses.
 */
public record CreateWorkflowTransitionRequest(
        @NotNull(message = "Source status ID is required")
        Long fromStatusId,

        @NotNull(message = "Target status ID is required")
        Long toStatusId,

        boolean requiresApproval,

        @Size(max = 500, message = "Condition expression must not exceed 500 characters")
        String conditionExpr
) {
}
