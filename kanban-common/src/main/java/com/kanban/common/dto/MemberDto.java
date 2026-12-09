package com.kanban.common.dto;

import com.kanban.common.enums.Role;

import java.time.Instant;

/**
 * Member assignment representation for organizations, teams, workspaces, and projects.
 */
public record MemberDto(
        Long userId,
        String username,
        String email,
        String fullName,
        Role role,
        Instant joinedAt
) {
}
