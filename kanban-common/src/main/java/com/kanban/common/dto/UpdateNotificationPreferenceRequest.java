package com.kanban.common.dto;

/**
 * Request to update a user's notification preferences.
 */
public record UpdateNotificationPreferenceRequest(
        boolean onAssign,
        boolean onComment,
        boolean onMention,
        boolean onDeadline,
        boolean onOverdue
) {
}
