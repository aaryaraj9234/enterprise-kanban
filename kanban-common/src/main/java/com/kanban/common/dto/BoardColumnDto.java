package com.kanban.common.dto;

import com.kanban.common.enums.WorkflowStatusCategory;

/**
 * Kanban board column mapped to a workflow status with optional WIP limit and task counter.
 */
public record BoardColumnDto(
        Long id,
        Long boardId,
        Long statusId,
        String statusCode,
        WorkflowStatusCategory statusCategory,
        String colorHex,
        String name,
        int sortOrder,
        Integer wipLimit,
        long taskCount,
        Long version
) {
}
