package com.kanban.common.dto;

import java.time.Instant;

/**
 * Workspace representation scoped to an organization.
 */
public record WorkspaceDto(
        Long id,
        Long organizationId,
        String name,
        String description,
        String settingsJson,
        boolean archived,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
