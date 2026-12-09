package com.kanban.common.dto;

import java.time.Instant;

/**
 * Organization summary and settings representation.
 */
public record OrganizationDto(
        Long id,
        String name,
        String slug,
        String settingsJson,
        boolean archived,
        Long createdBy,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
