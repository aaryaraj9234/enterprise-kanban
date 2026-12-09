package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Credentials submitted for user sign-in.
 */
public record LoginRequest(
        @NotBlank(message = "Username or email is required")
        String usernameOrEmail,

        @NotBlank(message = "Password is required")
        String password
) {
}
