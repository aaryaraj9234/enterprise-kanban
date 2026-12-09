package com.kanban.common.dto;

import java.time.Instant;
import java.util.List;

/**
 * Complete workflow definition including statuses and transition rules.
 */
public record WorkflowDto(
        Long id,
        Long projectId,
        String name,
        boolean template,
        Long version,
        Instant createdAt,
        Instant updatedAt,
        List<WorkflowStatusDto> statuses,
        List<WorkflowTransitionDto> transitions
) {
}
