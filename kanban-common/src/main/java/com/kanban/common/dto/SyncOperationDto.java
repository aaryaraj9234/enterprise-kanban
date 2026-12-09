package com.kanban.common.dto;

import com.kanban.common.enums.SyncOperationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Offline mutation operation replayed against the server on reconnection.
 */
public record SyncOperationDto(
        @NotBlank(message = "Operation ID is required")
        String operationId,

        @NotNull(message = "Operation type is required")
        SyncOperationType operationType,

        @NotNull(message = "Entity ID is required")
        Long entityId,

        Long baseVersion,

        @NotBlank(message = "Payload JSON is required")
        String payloadJson
) {
}
