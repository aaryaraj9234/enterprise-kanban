package com.kanban.common.dto;

import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Request to create a task on a Kanban board (defaults to the first board column when columnId is omitted).
 */
public record CreateTaskRequest(
        Long columnId,

        Long parentTaskId,

        @NotBlank(message = "Task title is required")
        @Size(min = 1, max = 255, message = "Title must be between 1 and 255 characters")
        String title,

        String description,

        TaskType taskType,

        TaskPriority priority,

        LocalDate startDate,

        LocalDate dueDate,

        @DecimalMin(value = "0.00", message = "Estimated hours must be non-negative")
        BigDecimal estimatedHours,

        @Size(max = 64, message = "Recurrence cron must not exceed 64 characters")
        String recurrenceCron,

        String customFieldsJson,

        List<Long> assigneeIds,

        List<Long> watcherIds,

        List<Long> labelIds
) {
}
