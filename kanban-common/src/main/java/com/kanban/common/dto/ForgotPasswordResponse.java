package com.kanban.common.dto;

/**
 * Response returned after initiating forgot-password recovery.
 */
public record ForgotPasswordResponse(
        String message,
        String devResetToken
) {
}
