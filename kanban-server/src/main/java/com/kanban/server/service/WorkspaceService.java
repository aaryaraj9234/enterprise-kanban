package com.kanban.server.service;

import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.UpdateWorkspaceRequest;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.TenantMapper;
import com.kanban.server.model.OrganizationEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.model.WorkspaceEntity;
import com.kanban.server.model.WorkspaceMemberEntity;
import com.kanban.server.repository.OrganizationRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.repository.WorkspaceMemberRepository;
import com.kanban.server.repository.WorkspaceRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Manages workspaces, workspace memberships, and archiving within an organization.
 */
@Service
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ActivityLogService activityLogService;

    public WorkspaceService(
            WorkspaceRepository workspaceRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            OrganizationRepository organizationRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator,
            ActivityLogService activityLogService
    ) {
        this.workspaceRepository = workspaceRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public WorkspaceDto createWorkspace(Long actorId, Long orgId, CreateWorkspaceRequest request) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        OrganizationEntity org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        UserEntity actor = findUserOrThrow(actorId);

        String name = request.name().trim();
        if (workspaceRepository.existsByOrganizationIdAndNameIgnoreCase(orgId, name)) {
            throw new ConflictException("Workspace with this name already exists in the organization");
        }

        WorkspaceEntity ws = new WorkspaceEntity();
        ws.setOrganization(org);
        ws.setName(name);
        ws.setDescription(request.description() == null ? null : request.description().trim());
        ws.setSettingsJson(normalizeJson(request.settingsJson()));
        WorkspaceEntity saved = workspaceRepository.save(ws);

        WorkspaceMemberEntity creatorMember = new WorkspaceMemberEntity();
        creatorMember.setWorkspace(saved);
        creatorMember.setUser(actor);
        creatorMember.setRole(Role.ORG_ADMIN);
        workspaceMemberRepository.save(creatorMember);

        activityLogService.record(
                orgId, null, null, actor,
                "WORKSPACE_CREATED", "WORKSPACE", saved.getId(),
                Map.of("name", saved.getName())
        );
        return TenantMapper.toWorkspaceDto(saved);
    }

    @Transactional(readOnly = true)
    public List<WorkspaceDto> listWorkspaces(Long userId, Long orgId, boolean includeArchived) {
        permissionEvaluator.requireOrganizationRole(userId, orgId, Role.VIEWER);
        List<WorkspaceEntity> all = includeArchived
                ? workspaceRepository.findAllByOrganizationIdOrderByNameAsc(orgId)
                : workspaceRepository.findAllByOrganizationIdAndArchivedFalseOrderByNameAsc(orgId);
        return all.stream()
                .filter(ws -> permissionEvaluator.resolveWorkspaceRole(userId, ws).isPresent())
                .map(TenantMapper::toWorkspaceDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public WorkspaceDto getWorkspace(Long userId, Long workspaceId) {
        permissionEvaluator.requireWorkspaceRole(userId, workspaceId, Role.VIEWER);
        return TenantMapper.toWorkspaceDto(findWorkspaceOrThrow(workspaceId));
    }

    @Transactional
    public WorkspaceDto updateWorkspace(Long actorId, Long workspaceId, UpdateWorkspaceRequest request) {
        permissionEvaluator.requireWorkspaceRole(actorId, workspaceId, Role.ORG_ADMIN);
        WorkspaceEntity ws = findWorkspaceOrThrow(workspaceId);
        if (request.version() != null && !request.version().equals(ws.getVersion())) {
            throw new ConflictException("Workspace was modified concurrently. Refresh and retry.");
        }

        String newName = request.name().trim();
        if (!ws.getName().equalsIgnoreCase(newName)
                && workspaceRepository.existsByOrganizationIdAndNameIgnoreCase(ws.getOrganization().getId(), newName)) {
            throw new ConflictException("Workspace with this name already exists in the organization");
        }

        ws.setName(newName);
        ws.setDescription(request.description() == null ? null : request.description().trim());
        if (request.settingsJson() != null) {
            ws.setSettingsJson(normalizeJson(request.settingsJson()));
        }
        WorkspaceEntity saved = workspaceRepository.saveAndFlush(ws);

        activityLogService.record(
                ws.getOrganization().getId(), null, null, findUserOrThrow(actorId),
                "WORKSPACE_UPDATED", "WORKSPACE", saved.getId(),
                Map.of("name", saved.getName())
        );
        return TenantMapper.toWorkspaceDto(saved);
    }

    @Transactional
    public WorkspaceDto setArchived(Long actorId, Long workspaceId, boolean archived) {
        permissionEvaluator.requireWorkspaceRole(actorId, workspaceId, Role.ORG_ADMIN);
        WorkspaceEntity ws = findWorkspaceOrThrow(workspaceId);
        ws.setArchived(archived);
        WorkspaceEntity saved = workspaceRepository.saveAndFlush(ws);

        activityLogService.record(
                ws.getOrganization().getId(), null, null, findUserOrThrow(actorId),
                archived ? "WORKSPACE_ARCHIVED" : "WORKSPACE_RESTORED", "WORKSPACE", saved.getId(),
                Map.of("archived", archived)
        );
        return TenantMapper.toWorkspaceDto(saved);
    }

    @Transactional(readOnly = true)
    public List<MemberDto> listMembers(Long userId, Long workspaceId) {
        permissionEvaluator.requireWorkspaceRole(userId, workspaceId, Role.VIEWER);
        return workspaceMemberRepository.findAllByWorkspaceIdOrderByJoinedAtAsc(workspaceId)
                .stream()
                .map(TenantMapper::toMemberDto)
                .toList();
    }

    @Transactional
    public MemberDto assignMemberRole(Long actorId, Long workspaceId, AssignMemberRoleRequest request) {
        permissionEvaluator.requireWorkspaceRole(actorId, workspaceId, Role.ORG_ADMIN);
        WorkspaceEntity ws = findWorkspaceOrThrow(workspaceId);
        UserEntity target = findUserOrThrow(request.userId());

        WorkspaceMemberEntity member = workspaceMemberRepository
                .findByWorkspaceIdAndUserId(workspaceId, target.getId())
                .orElseGet(() -> {
                    WorkspaceMemberEntity created = new WorkspaceMemberEntity();
                    created.setWorkspace(ws);
                    created.setUser(target);
                    return created;
                });
        member.setRole(request.role());
        WorkspaceMemberEntity saved = workspaceMemberRepository.save(member);

        activityLogService.record(
                ws.getOrganization().getId(), null, null, findUserOrThrow(actorId),
                "WORKSPACE_MEMBER_UPDATED", "WORKSPACE", workspaceId,
                Map.of("username", target.getUsername(), "role", request.role().name())
        );
        return TenantMapper.toMemberDto(saved);
    }

    @Transactional
    public void removeMember(Long actorId, Long workspaceId, Long targetUserId) {
        permissionEvaluator.requireWorkspaceRole(actorId, workspaceId, Role.ORG_ADMIN);
        WorkspaceEntity ws = findWorkspaceOrThrow(workspaceId);
        workspaceMemberRepository.deleteByWorkspaceIdAndUserId(workspaceId, targetUserId);
        activityLogService.record(
                ws.getOrganization().getId(), null, null, findUserOrThrow(actorId),
                "WORKSPACE_MEMBER_REMOVED", "WORKSPACE", workspaceId,
                Map.of("userId", targetUserId)
        );
    }

    private WorkspaceEntity findWorkspaceOrThrow(Long workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }

    private String normalizeJson(String json) {
        return (json == null || json.isBlank()) ? null : json.trim();
    }
}
