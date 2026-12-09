package com.kanban.common.dto;

import com.kanban.common.enums.WorkflowStatusCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request to add or update a status in a workflow.
 */
public record CreateWorkflowStatusRequest(
        @NotBlank(message = "Status code is required")
        @Size(min = 2, max = 48, message = "Status code must be between 2 and 48 characters")
        @Pattern(regexp = "^[A-Z0-9_]+$", message = "Status code must be uppercase letters, digits, and underscores")
        String code,

        @NotBlank(message = "Status name is required")
        @Size(min = 1, max = 80, message = "Status name must be between 1 and 80 characters")
        String name,

        @NotNull(message = "Status category is required")
        WorkflowStatusCategory category,

        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Color must be a 6-digit hex code like #3B82F6")
        String colorHex,

        int sortOrder,

        boolean terminal
) {
}
