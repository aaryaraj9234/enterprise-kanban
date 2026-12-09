package com.kanban.server.mapper;

import com.kanban.common.dto.ActivityLogDto;
import com.kanban.common.dto.InvitationDto;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.TeamDto;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.Role;
import com.kanban.server.model.ActivityLogEntity;
import com.kanban.server.model.InvitationEntity;
import com.kanban.server.model.OrganizationEntity;
import com.kanban.server.model.OrganizationMemberEntity;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.ProjectMemberEntity;
import com.kanban.server.model.TeamEntity;
import com.kanban.server.model.TeamMemberEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.model.WorkspaceEntity;
import com.kanban.server.model.WorkspaceMemberEntity;

import java.util.List;

/**
 * Maps tenant, membership, invitation, and activity entities to shared DTOs.
 */
public final class TenantMapper {

    private TenantMapper() {
    }

    public static OrganizationDto toOrganizationDto(OrganizationEntity entity) {
        return new OrganizationDto(
                entity.getId(),
                entity.getName(),
                entity.getSlug(),
                entity.getSettingsJson(),
                entity.isArchived(),
                entity.getCreatedBy().getId(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    public static TeamDto toTeamDto(TeamEntity entity, List<TeamMemberEntity> members) {
        List<MemberDto> memberDtos = members.stream()
                .map(m -> toMemberDto(m.getUser(), null, m.getAddedAt()))
                .toList();
        return new TeamDto(
                entity.getId(),
                entity.getOrganization().getId(),
                entity.getName(),
                entity.getDescription(),
                entity.getCreatedAt(),
                memberDtos
        );
    }

    public static WorkspaceDto toWorkspaceDto(WorkspaceEntity entity) {
        return new WorkspaceDto(
                entity.getId(),
                entity.getOrganization().getId(),
                entity.getName(),
                entity.getDescription(),
                entity.getSettingsJson(),
                entity.isArchived(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    public static ProjectDto toProjectDto(ProjectEntity entity) {
        UserEntity manager = entity.getManager();
        return new ProjectDto(
                entity.getId(),
                entity.getWorkspace().getId(),
                entity.getProjectKey(),
                entity.getName(),
                entity.getDescription(),
                entity.getGoal(),
                manager != null ? manager.getId() : null,
                manager != null ? manager.getUsername() : null,
                entity.getStartDate(),
                entity.getDueDate(),
                entity.getProgressPercent(),
                entity.isTemplate(),
                entity.isArchived(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    public static MemberDto toMemberDto(OrganizationMemberEntity member) {
        return toMemberDto(member.getUser(), member.getRole(), member.getJoinedAt());
    }

    public static MemberDto toMemberDto(WorkspaceMemberEntity member) {
        return toMemberDto(member.getUser(), member.getRole(), member.getJoinedAt());
    }

    public static MemberDto toMemberDto(ProjectMemberEntity member) {
        return toMemberDto(member.getUser(), member.getRole(), member.getJoinedAt());
    }

    public static MemberDto toMemberDto(UserEntity user, Role role, java.time.Instant joinedAt) {
        return new MemberDto(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                role,
                joinedAt
        );
    }

    public static InvitationDto toInvitationDto(InvitationEntity entity, String devRawToken) {
        return new InvitationDto(
                entity.getId(),
                entity.getOrganization().getId(),
                entity.getWorkspace() != null ? entity.getWorkspace().getId() : null,
                entity.getProject() != null ? entity.getProject().getId() : null,
                entity.getEmail(),
                entity.getRole(),
                entity.getStatus().name(),
                entity.getExpiresAt(),
                entity.getInvitedBy().getId(),
                entity.getCreatedAt(),
                devRawToken
        );
    }

    public static ActivityLogDto toActivityLogDto(ActivityLogEntity entity) {
        return new ActivityLogDto(
                entity.getId(),
                entity.getOrganizationId(),
                entity.getProjectId(),
                entity.getTaskId(),
                entity.getActor().getId(),
                entity.getActor().getUsername(),
                entity.getAction(),
                entity.getEntityType(),
                entity.getEntityId(),
                entity.getDiffJson(),
                entity.getCreatedAt()
        );
    }
}
