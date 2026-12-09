package com.kanban.common.dto;

import java.time.Instant;

/**
 * User-saved dynamic task filter configuration.
 */
public record SavedFilterDto(
        Long id,
        Long userId,
        Long projectId,
        String name,
        String filterCriteriaJson,
        Instant createdAt
) {
}
