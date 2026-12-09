package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request containing an opaque refresh token for rotation or logout.
 */
public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token is required")
        String refreshToken
) {
}
