package com.kanban.common.dto;

/**
 * Project-scoped label tag attached to tasks.
 */
public record LabelDto(
        Long id,
        Long projectId,
        String name,
        String colorHex
) {
}
