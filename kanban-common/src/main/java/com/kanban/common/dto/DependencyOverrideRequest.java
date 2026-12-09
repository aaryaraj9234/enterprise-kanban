package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request by an authorized manager to record an explicit dependency override reason.
 */
public record DependencyOverrideRequest(
        @NotBlank(message = "Override reason is required")
        @Size(min = 5, max = 500, message = "Override reason must be between 5 and 500 characters")
        String reason
) {
}
