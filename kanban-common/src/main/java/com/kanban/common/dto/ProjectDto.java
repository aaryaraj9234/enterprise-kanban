package com.kanban.common.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Project representation scoped to a workspace.
 */
public record ProjectDto(
        Long id,
        Long workspaceId,
        String projectKey,
        String name,
        String description,
        String goal,
        Long managerId,
        String managerUsername,
        LocalDate startDate,
        LocalDate dueDate,
        BigDecimal progressPercent,
        boolean template,
        boolean archived,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
