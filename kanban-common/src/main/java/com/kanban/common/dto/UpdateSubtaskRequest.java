package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Request to update a subtask's title, assignee, due date, or completion flag.
 */
public record UpdateSubtaskRequest(
        @NotBlank(message = "Subtask title is required")
        @Size(min = 1, max = 255, message = "Subtask title must be between 1 and 255 characters")
        String title,

        Long assigneeId,

        LocalDate dueDate,

        boolean completed,

        Long version
) {
}
