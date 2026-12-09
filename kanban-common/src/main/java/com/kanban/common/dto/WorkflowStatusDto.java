package com.kanban.common.dto;

import com.kanban.common.enums.WorkflowStatusCategory;

/**
 * Workflow status definition belonging to a workflow.
 */
public record WorkflowStatusDto(
        Long id,
        Long workflowId,
        String code,
        String name,
        WorkflowStatusCategory category,
        String colorHex,
        int sortOrder,
        boolean terminal
) {
}
