package com.kanban.common.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to update a Kanban board column's name or WIP limit.
 */
public record UpdateBoardColumnRequest(
        @NotBlank(message = "Column name is required")
        @Size(min = 1, max = 100, message = "Column name must be between 1 and 100 characters")
        String name,

        @Min(value = 1, message = "WIP limit must be at least 1 when set")
        Integer wipLimit,

        Long version
) {
}
