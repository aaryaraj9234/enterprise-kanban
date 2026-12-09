package com.kanban.common.dto;

import com.kanban.common.enums.DependencyType;

import java.time.Instant;

/**
 * Directed dependency relationship between a predecessor and successor task.
 */
public record TaskDependencyDto(
        Long id,
        Long predecessorTaskId,
        String predecessorTaskKey,
        String predecessorTitle,
        boolean predecessorTerminal,
        Long successorTaskId,
        String successorTaskKey,
        String successorTitle,
        DependencyType dependencyType,
        boolean currentlyBlocking,
        Long overrideApprovedBy,
        String overrideApprovedByUsername,
        String overrideReason,
        Instant createdAt
) {
}
