package com.kanban.common.dto;

import java.time.Instant;

/**
 * Per-user notification delivery preferences.
 */
public record NotificationPreferenceDto(
        Long userId,
        boolean onAssign,
        boolean onComment,
        boolean onMention,
        boolean onDeadline,
        boolean onOverdue,
        Instant updatedAt
) {
}
