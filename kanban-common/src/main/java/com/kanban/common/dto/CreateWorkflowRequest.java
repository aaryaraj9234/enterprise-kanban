package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to create a custom workflow inside a project.
 */
public record CreateWorkflowRequest(
        @NotBlank(message = "Workflow name is required")
        @Size(min = 2, max = 120, message = "Workflow name must be between 2 and 120 characters")
        String name,

        boolean template
) {
}
