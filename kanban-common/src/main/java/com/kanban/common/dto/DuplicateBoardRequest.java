package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to duplicate an existing board or board template under a new name.
 */
public record DuplicateBoardRequest(
        @NotBlank(message = "New board name is required")
        @Size(min = 2, max = 150, message = "Board name must be between 2 and 150 characters")
        String name
) {
}
