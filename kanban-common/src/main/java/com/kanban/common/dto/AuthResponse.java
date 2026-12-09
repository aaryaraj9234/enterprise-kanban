package com.kanban.common.dto;

/**
 * Authentication response containing short-lived JWT access token, rotating refresh token, and profile.
 */
public record AuthResponse(
        String accessToken,
        String refreshToken,
        long expiresInSeconds,
        UserProfileDto user
) {
}
