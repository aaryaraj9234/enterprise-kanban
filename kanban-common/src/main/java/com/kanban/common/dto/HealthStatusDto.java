package com.kanban.common.dto;

import java.time.Instant;

/**
 * Public API health summary returned by the backend service.
 */
public record HealthStatusDto(
        String service,
        String status,
        String version,
        Instant timestamp
) {
}
