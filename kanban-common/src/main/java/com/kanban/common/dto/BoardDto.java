package com.kanban.common.dto;

import java.time.Instant;
import java.util.List;

/**
 * Kanban board representation including its workflow reference and ordered columns.
 */
public record BoardDto(
        Long id,
        Long projectId,
        Long workflowId,
        String workflowName,
        String name,
        boolean template,
        boolean archived,
        Long version,
        Instant createdAt,
        Instant updatedAt,
        List<BoardColumnDto> columns
) {
}
