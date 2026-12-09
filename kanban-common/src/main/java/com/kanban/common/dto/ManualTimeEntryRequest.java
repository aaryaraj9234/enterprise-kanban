package com.kanban.common.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Request to log a manual time entry on a task.
 */
public record ManualTimeEntryRequest(
        @NotNull(message = "Start timestamp is required")
        Instant startedAt,

        @Min(value = 1, message = "Duration must be at least 1 minute")
        int durationMinutes,

        @Size(max = 500, message = "Note must not exceed 500 characters")
        String note
) {
}
