package com.kanban.server.security;

import com.kanban.common.enums.Role;
import com.kanban.server.exception.ForbiddenException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.model.OrganizationMemberEntity;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.ProjectMemberEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.model.WorkspaceEntity;
import com.kanban.server.model.WorkspaceMemberEntity;
import com.kanban.server.repository.OrganizationMemberRepository;
import com.kanban.server.repository.OrganizationRepository;
import com.kanban.server.repository.ProjectMemberRepository;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.repository.WorkspaceMemberRepository;
import com.kanban.server.repository.WorkspaceRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Evaluates hierarchical RBAC permissions across Organization -> Workspace -> Project scopes.
 */
@Component("kanbanAuth")
public class KanbanPermissionEvaluator {

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository organizationMemberRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;

    public KanbanPermissionEvaluator(
            UserRepository userRepository,
            OrganizationRepository organizationRepository,
            OrganizationMemberRepository organizationMemberRepository,
            WorkspaceRepository workspaceRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository
    ) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.organizationMemberRepository = organizationMemberRepository;
        this.workspaceRepository = workspaceRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
    }

    @Transactional(readOnly = true)
    public Role requireOrganizationRole(Long userId, Long organizationId, Role requiredRole) {
        if (!organizationRepository.existsById(organizationId)) {
            throw new ResourceNotFoundException("Organization not found");
        }
        Role effective = resolveOrganizationRole(userId, organizationId)
                .orElseThrow(() -> new ForbiddenException("You do not have access to this organization"));
        if (!effective.hasAtLeast(requiredRole)) {
            throw new ForbiddenException("Insufficient permissions for organization action");
        }
        return effective;
    }

    @Transactional(readOnly = true)
    public Role requireWorkspaceRole(Long userId, Long workspaceId, Role requiredRole) {
        WorkspaceEntity workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
        Role effective = resolveWorkspaceRole(userId, workspace)
                .orElseThrow(() -> new ForbiddenException("You do not have access to this workspace"));
        if (!effective.hasAtLeast(requiredRole)) {
            throw new ForbiddenException("Insufficient permissions for workspace action");
        }
        return effective;
    }

    @Transactional(readOnly = true)
    public Role requireProjectRole(Long userId, Long projectId, Role requiredRole) {
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        Role effective = resolveProjectRole(userId, project)
                .orElseThrow(() -> new ForbiddenException("You do not have access to this project"));
        if (!effective.hasAtLeast(requiredRole)) {
            throw new ForbiddenException("Insufficient permissions for project action");
        }
        return effective;
    }

    @Transactional(readOnly = true)
    public Optional<Role> resolveOrganizationRole(Long userId, Long organizationId) {
        if (isSuperAdmin(userId)) {
            return Optional.of(Role.SUPER_ADMIN);
        }
        return organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, userId)
                .map(OrganizationMemberEntity::getRole);
    }

    @Transactional(readOnly = true)
    public Optional<Role> resolveWorkspaceRole(Long userId, WorkspaceEntity workspace) {
        if (isSuperAdmin(userId)) {
            return Optional.of(Role.SUPER_ADMIN);
        }
        Role orgRole = organizationMemberRepository
                .findByOrganizationIdAndUserId(workspace.getOrganization().getId(), userId)
                .map(OrganizationMemberEntity::getRole)
                .orElse(null);
        Role inherited = orgRole != null && orgRole.hasAtLeast(Role.ORG_ADMIN) ? orgRole : null;
        Role wsRole = workspaceMemberRepository
                .findByWorkspaceIdAndUserId(workspace.getId(), userId)
                .map(WorkspaceMemberEntity::getRole)
                .orElse(null);
        return maxRole(inherited, wsRole);
    }

    @Transactional(readOnly = true)
    public Optional<Role> resolveProjectRole(Long userId, ProjectEntity project) {
        if (isSuperAdmin(userId)) {
            return Optional.of(Role.SUPER_ADMIN);
        }
        WorkspaceEntity workspace = project.getWorkspace();
        Role wsEffective = resolveWorkspaceRole(userId, workspace).orElse(null);
        Role inherited = wsEffective != null && wsEffective.hasAtLeast(Role.PROJECT_MANAGER) ? wsEffective : null;
        Role projRole = projectMemberRepository
                .findByProjectIdAndUserId(project.getId(), userId)
                .map(ProjectMemberEntity::getRole)
                .orElse(null);
        return maxRole(inherited, projRole);
    }

    public boolean isSuperAdmin(Long userId) {
        return userRepository.findById(userId)
                .map(UserEntity::getSystemRole)
                .filter(r -> r == Role.SUPER_ADMIN)
                .isPresent();
    }

    private Optional<Role> maxRole(Role a, Role b) {
        if (a == null) {
            return Optional.ofNullable(b);
        }
        if (b == null) {
            return Optional.of(a);
        }
        return Optional.of(a.level() >= b.level() ? a : b);
    }
}
