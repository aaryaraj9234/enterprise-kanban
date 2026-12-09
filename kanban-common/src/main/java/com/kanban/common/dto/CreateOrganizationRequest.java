package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request to create a new organization tenant.
 */
public record CreateOrganizationRequest(
        @NotBlank(message = "Organization name is required")
        @Size(min = 2, max = 150, message = "Organization name must be between 2 and 150 characters")
        String name,

        @Size(min = 2, max = 120, message = "Slug must be between 2 and 120 characters")
        @Pattern(regexp = "^[a-z0-9-]+$", message = "Slug may only contain lowercase letters, numbers, and hyphens")
        String slug,

        String settingsJson
) {
}
