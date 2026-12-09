package com.kanban.common.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * Request to reorder all columns on a Kanban board using their ordered IDs.
 */
public record ReorderBoardColumnsRequest(
        @NotEmpty(message = "Column ID list must not be empty")
        List<Long> orderedColumnIds
) {
}
