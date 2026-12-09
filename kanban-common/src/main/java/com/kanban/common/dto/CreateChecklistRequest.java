package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to create a checklist on a task.
 */
public record CreateChecklistRequest(
        @NotBlank(message = "Checklist title is required")
        @Size(min = 1, max = 150, message = "Checklist title must be between 1 and 150 characters")
        String title
) {
}
