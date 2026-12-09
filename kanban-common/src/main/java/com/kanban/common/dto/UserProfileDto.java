package com.kanban.common.dto;

import com.kanban.common.enums.Role;

import java.time.Instant;

/**
 * Public user profile representation excluding sensitive credentials.
 */
public record UserProfileDto(
        Long id,
        String username,
        String email,
        String fullName,
        String avatarPath,
        Role systemRole,
        String accountStatus,
        Long version,
        Instant createdAt
) {
}
