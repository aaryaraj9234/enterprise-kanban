package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request to post a top-level or reply comment on a task.
 */
public record CreateCommentRequest(
        Long parentCommentId,

        @NotBlank(message = "Comment body is required")
        @Size(min = 1, max = 5000, message = "Comment must not exceed 5000 characters")
        String body
) {
}
