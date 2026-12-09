package com.kanban.common.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request to add a column to a Kanban board.
 */
public record CreateBoardColumnRequest(
        @NotNull(message = "Status ID is required")
        Long statusId,

        @NotBlank(message = "Column name is required")
        @Size(min = 1, max = 100, message = "Column name must be between 1 and 100 characters")
        String name,

        @Min(value = 1, message = "WIP limit must be at least 1 when set")
        Integer wipLimit
) {
}
