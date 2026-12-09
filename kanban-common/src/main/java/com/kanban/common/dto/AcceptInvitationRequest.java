package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request to accept an issued invitation token as the authenticated user.
 */
public record AcceptInvitationRequest(
        @NotBlank(message = "Invitation token is required")
        String token
) {
}
