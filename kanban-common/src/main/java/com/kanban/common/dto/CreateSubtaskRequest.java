package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Request to create a subtask under a task.
 */
public record CreateSubtaskRequest(
        @NotBlank(message = "Subtask title is required")
        @Size(min = 1, max = 255, message = "Subtask title must be between 1 and 255 characters")
        String title,

        Long assigneeId,

        LocalDate dueDate
) {
}
