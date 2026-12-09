package com.kanban.common.dto;

import java.time.Instant;

/**
 * Execution audit entry for an automation rule evaluation.
 */
public record AutomationExecutionDto(
        Long id,
        Long ruleId,
        String ruleName,
        Long taskId,
        String status,
        String errorMessage,
        Instant executedAt
) {
}
