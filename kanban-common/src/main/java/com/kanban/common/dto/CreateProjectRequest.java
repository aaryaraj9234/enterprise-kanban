package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Request to create a project inside a workspace.
 */
public record CreateProjectRequest(
        @NotBlank(message = "Project key is required")
        @Size(min = 2, max = 16, message = "Project key must be between 2 and 16 characters")
        @Pattern(regexp = "^[A-Z0-9]+$", message = "Project key must be uppercase letters and digits")
        String projectKey,

        @NotBlank(message = "Project name is required")
        @Size(min = 2, max = 150, message = "Project name must be between 2 and 150 characters")
        String name,

        String description,

        @Size(max = 500, message = "Goal must not exceed 500 characters")
        String goal,

        Long managerId,

        LocalDate startDate,

        LocalDate dueDate,

        boolean template
) {
}
