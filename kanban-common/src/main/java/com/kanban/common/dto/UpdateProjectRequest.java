package com.kanban.common.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Request to update project details, manager, schedule, or progress.
 */
public record UpdateProjectRequest(
        @NotBlank(message = "Project name is required")
        @Size(min = 2, max = 150, message = "Project name must be between 2 and 150 characters")
        String name,

        String description,

        @Size(max = 500, message = "Goal must not exceed 500 characters")
        String goal,

        Long managerId,

        LocalDate startDate,

        LocalDate dueDate,

        @DecimalMin(value = "0.00", message = "Progress must be at least 0")
        @DecimalMax(value = "100.00", message = "Progress must not exceed 100")
        BigDecimal progressPercent,

        boolean template,

        Long version
) {
}
