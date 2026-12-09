package com.kanban.common.dto;

import java.time.Instant;

/**
 * Threaded comment representation on a task.
 */
public record CommentDto(
        Long id,
        Long taskId,
        Long parentCommentId,
        Long authorId,
        String authorUsername,
        String authorFullName,
        String body,
        boolean edited,
        boolean deleted,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
