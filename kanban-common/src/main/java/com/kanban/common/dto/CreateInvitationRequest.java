package com.kanban.common.dto;

import com.kanban.common.enums.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request to issue a tokenized invitation to an organization, workspace, or project.
 */
public record CreateInvitationRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email format is invalid")
        @Size(max = 190, message = "Email must not exceed 190 characters")
        String email,

        @NotNull(message = "Role is required")
        Role role,

        Long workspaceId,

        Long projectId
) {
}
