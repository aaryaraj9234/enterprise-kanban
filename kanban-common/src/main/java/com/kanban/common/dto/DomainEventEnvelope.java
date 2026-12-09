package com.kanban.common.dto;

import java.time.Instant;

/**
 * Real-time domain event payload broadcast over STOMP WebSocket topics.
 */
public record DomainEventEnvelope(
        String eventType,
        Long projectId,
        Long boardId,
        Long entityId,
        String actorUsername,
        Long version,
        String summary,
        Instant occurredAt
) {
}
