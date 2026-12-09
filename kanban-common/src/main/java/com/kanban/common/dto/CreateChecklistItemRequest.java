package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to add an item to a checklist.
 */
public record CreateChecklistItemRequest(
        @NotBlank(message = "Checklist item content is required")
        @Size(min = 1, max = 300, message = "Content must be between 1 and 300 characters")
        String content
) {
}
