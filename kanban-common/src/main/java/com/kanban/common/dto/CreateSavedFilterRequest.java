package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to persist a named task filter.
 */
public record CreateSavedFilterRequest(
        Long projectId,

        @NotBlank(message = "Filter name is required")
        @Size(min = 2, max = 120, message = "Filter name must be between 2 and 120 characters")
        String name,

        @NotBlank(message = "Filter criteria JSON is required")
        String filterCriteriaJson
) {
}
