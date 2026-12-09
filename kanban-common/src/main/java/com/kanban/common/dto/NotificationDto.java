package com.kanban.common.dto;

import com.kanban.common.enums.NotificationType;

import java.time.Instant;

/**
 * In-app user notification payload.
 */
public record NotificationDto(
        Long id,
        Long recipientId,
        NotificationType type,
        String title,
        String message,
        String entityType,
        Long entityId,
        boolean read,
        Instant createdAt
) {
}
