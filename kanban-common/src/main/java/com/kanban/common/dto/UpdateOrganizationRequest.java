package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to update organization metadata and settings.
 */
public record UpdateOrganizationRequest(
        @NotBlank(message = "Organization name is required")
        @Size(min = 2, max = 150, message = "Organization name must be between 2 and 150 characters")
        String name,

        String settingsJson,

        Long version
) {
}
