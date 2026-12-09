package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request to duplicate an existing project or template under a new project key and name.
 */
public record DuplicateProjectRequest(
        @NotBlank(message = "New project key is required")
        @Size(min = 2, max = 16, message = "Project key must be between 2 and 16 characters")
        @Pattern(regexp = "^[A-Z0-9]+$", message = "Project key must be uppercase letters and digits")
        String projectKey,

        @NotBlank(message = "New project name is required")
        @Size(min = 2, max = 150, message = "Project name must be between 2 and 150 characters")
        String name
) {
}
