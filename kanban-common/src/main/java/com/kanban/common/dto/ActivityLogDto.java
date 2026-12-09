package com.kanban.common.dto;

import java.time.Instant;

/**
 * Immutable audit/activity event record scoped to an organization, project, or task.
 */
public record ActivityLogDto(
        Long id,
        Long organizationId,
        Long projectId,
        Long taskId,
        Long actorId,
        String actorUsername,
        String action,
        String entityType,
        Long entityId,
        String diffJson,
        Instant createdAt
) {
}
