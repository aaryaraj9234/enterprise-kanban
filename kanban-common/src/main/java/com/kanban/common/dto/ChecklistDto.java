package com.kanban.common.dto;

import java.util.List;

/**
 * Checklist section on a task with its ordered items and completion progress.
 */
public record ChecklistDto(
        Long id,
        Long taskId,
        String title,
        int sortOrder,
        List<ChecklistItemDto> items
) {
}
