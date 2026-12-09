package com.kanban.common.dto;

import com.kanban.common.enums.SyncStatus;

/**
 * Per-operation outcome returned by the offline sync replay endpoint.
 */
public record SyncResultDto(
        String operationId,
        SyncStatus status,
        Long currentVersion,
        String message
) {
}
