package com.kanban.common.dto;

import java.time.Instant;

/**
 * Task time entry payload for live timers and manual work logs.
 */
public record TimeEntryDto(
        Long id,
        Long taskId,
        String taskKey,
        Long userId,
        String username,
        Instant startedAt,
        Instant endedAt,
        int durationMinutes,
        String entryType,
        String note,
        boolean running,
        Instant createdAt
) {
}
