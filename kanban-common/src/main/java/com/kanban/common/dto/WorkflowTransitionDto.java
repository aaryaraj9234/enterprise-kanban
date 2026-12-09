package com.kanban.common.dto;

/**
 * Allowed status transition rule within a workflow.
 */
public record WorkflowTransitionDto(
        Long id,
        Long workflowId,
        Long fromStatusId,
        String fromStatusCode,
        Long toStatusId,
        String toStatusCode,
        boolean requiresApproval,
        String conditionExpr
) {
}
