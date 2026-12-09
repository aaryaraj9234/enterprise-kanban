package com.kanban.common.dto;

import com.kanban.common.enums.Role;

import java.time.Instant;

/**
 * Tokenized invitation summary (raw token is exposed only in non-prod dev mode on creation).
 */
public record InvitationDto(
        Long id,
        Long organizationId,
        Long workspaceId,
        Long projectId,
        String email,
        Role role,
        String status,
        Instant expiresAt,
        Long invitedBy,
        Instant createdAt,
        String devInvitationToken
) {
}
