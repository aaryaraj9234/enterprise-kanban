package com.kanban.common.dto;

/**
 * Individual item inside a task checklist.
 */
public record ChecklistItemDto(
        Long id,
        Long checklistId,
        String content,
        boolean completed,
        int sortOrder
) {
}
