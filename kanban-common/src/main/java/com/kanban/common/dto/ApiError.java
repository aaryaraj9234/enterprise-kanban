package com.kanban.common.dto;

import java.time.Instant;
import java.util.Map;

/**
 * Standardized error payload returned by all REST endpoints.
 */
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        Map<String, String> fieldErrors
) {
    public static ApiError of(int status, String error, String message, String path) {
        return new ApiError(Instant.now(), status, error, message, path, Map.of());
    }

    public static ApiError validation(int status, String message, String path, Map<String, String> fieldErrors) {
        return new ApiError(Instant.now(), status, "Validation Failed", message, path,
                fieldErrors == null ? Map.of() : Map.copyOf(fieldErrors));
    }
}
