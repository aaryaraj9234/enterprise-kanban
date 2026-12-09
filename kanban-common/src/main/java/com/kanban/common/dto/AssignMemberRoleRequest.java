package com.kanban.common.dto;

import com.kanban.common.enums.Role;
import jakarta.validation.constraints.NotNull;

/**
 * Request to add or update a member's role within an organization, workspace, or project.
 */
public record AssignMemberRoleRequest(
        @NotNull(message = "User ID is required")
        Long userId,

        @NotNull(message = "Role is required")
        Role role
) {
}
