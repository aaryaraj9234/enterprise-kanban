package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to create a Kanban board in a project (uses project's default workflow when workflowId is omitted).
 */
public record CreateBoardRequest(
        @NotBlank(message = "Board name is required")
        @Size(min = 2, max = 150, message = "Board name must be between 2 and 150 characters")
        String name,

        Long workflowId,

        boolean template
) {
}
