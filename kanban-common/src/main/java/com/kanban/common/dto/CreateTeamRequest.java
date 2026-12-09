package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to create or update a team inside an organization.
 */
public record CreateTeamRequest(
        @NotBlank(message = "Team name is required")
        @Size(min = 2, max = 120, message = "Team name must be between 2 and 120 characters")
        String name,

        @Size(max = 500, message = "Description must not exceed 500 characters")
        String description
) {
}
