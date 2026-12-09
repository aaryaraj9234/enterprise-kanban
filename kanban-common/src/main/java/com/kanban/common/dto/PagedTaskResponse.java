package com.kanban.common.dto;

import java.util.List;

/**
 * Paginated task search response.
 */
public record PagedTaskResponse(
        List<TaskDto> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
