package com.kanban.server.service;

import com.kanban.common.dto.AcceptInvitationRequest;
import com.kanban.common.dto.CreateInvitationRequest;
import com.kanban.common.dto.InvitationDto;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ForbiddenException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.exception.UnauthorizedException;
import com.kanban.server.mapper.TenantMapper;
import com.kanban.server.model.InvitationEntity;
import com.kanban.server.model.OrganizationEntity;
import com.kanban.server.model.OrganizationMemberEntity;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.ProjectMemberEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.model.WorkspaceEntity;
import com.kanban.server.model.WorkspaceMemberEntity;
import com.kanban.server.repository.InvitationRepository;
import com.kanban.server.repository.OrganizationMemberRepository;
import com.kanban.server.repository.OrganizationRepository;
import com.kanban.server.repository.ProjectMemberRepository;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.repository.WorkspaceMemberRepository;
import com.kanban.server.repository.WorkspaceRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import com.kanban.server.security.SecurityProperties;
import com.kanban.server.security.TokenHashingUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages tokenized member invitations across organization, workspace, and project scopes.
 */
@Service
public class InvitationService {

    private final InvitationRepository invitationRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository organizationMemberRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final SecurityProperties securityProperties;
    private final ActivityLogService activityLogService;

    public InvitationService(
            InvitationRepository invitationRepository,
            OrganizationRepository organizationRepository,
            OrganizationMemberRepository organizationMemberRepository,
            WorkspaceRepository workspaceRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator,
            SecurityProperties securityProperties,
            ActivityLogService activityLogService
    ) {
        this.invitationRepository = invitationRepository;
        this.organizationRepository = organizationRepository;
        this.organizationMemberRepository = organizationMemberRepository;
        this.workspaceRepository = workspaceRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
        this.securityProperties = securityProperties;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public InvitationDto createInvitation(Long actorId, Long orgId, CreateInvitationRequest request) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        OrganizationEntity org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        UserEntity actor = findUserOrThrow(actorId);

        WorkspaceEntity workspace = null;
        if (request.workspaceId() != null) {
            workspace = workspaceRepository.findById(request.workspaceId())
                    .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
            if (!workspace.getOrganization().getId().equals(orgId)) {
                throw new IllegalArgumentException("Workspace does not belong to this organization");
            }
        }

        ProjectEntity project = null;
        if (request.projectId() != null) {
            project = projectRepository.findById(request.projectId())
                    .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
            if (!project.getWorkspace().getOrganization().getId().equals(orgId)) {
                throw new IllegalArgumentException("Project does not belong to this organization");
            }
            if (workspace == null) {
                workspace = project.getWorkspace();
            } else if (!project.getWorkspace().getId().equals(workspace.getId())) {
                throw new IllegalArgumentException("Project does not belong to the specified workspace");
            }
        }

        String rawToken = TokenHashingUtil.generateOpaqueToken();
        InvitationEntity invitation = new InvitationEntity();
        invitation.setOrganization(org);
        invitation.setWorkspace(workspace);
        invitation.setProject(project);
        invitation.setEmail(request.email().trim().toLowerCase(Locale.ROOT));
        invitation.setRole(request.role());
        invitation.setTokenHash(TokenHashingUtil.sha256Hex(rawToken));
        invitation.setStatus(InvitationEntity.Status.PENDING);
        invitation.setExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS));
        invitation.setInvitedBy(actor);

        InvitationEntity saved = invitationRepository.save(invitation);
        activityLogService.record(
                orgId, project != null ? project.getId() : null, null, actor,
                "INVITATION_CREATED", "INVITATION", saved.getId(),
                Map.of("email", saved.getEmail(), "role", saved.getRole().name())
        );

        String devPreview = securityProperties.getAuth().isExposeResetTokenInDev() ? rawToken : null;
        return TenantMapper.toInvitationDto(saved, devPreview);
    }

    @Transactional(readOnly = true)
    public List<InvitationDto> listInvitations(Long userId, Long orgId) {
        permissionEvaluator.requireOrganizationRole(userId, orgId, Role.ORG_ADMIN);
        return invitationRepository.findAllByOrganizationIdOrderByCreatedAtDesc(orgId)
                .stream()
                .map(inv -> TenantMapper.toInvitationDto(inv, null))
                .toList();
    }

    @Transactional
    public void revokeInvitation(Long actorId, Long orgId, Long invitationId) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        InvitationEntity invitation = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
        if (!invitation.getOrganization().getId().equals(orgId)) {
            throw new ResourceNotFoundException("Invitation does not belong to this organization");
        }
        invitation.setStatus(InvitationEntity.Status.REVOKED);
        invitationRepository.save(invitation);
    }

    @Transactional
    public InvitationDto acceptInvitation(Long userId, AcceptInvitationRequest request) {
        String hash = TokenHashingUtil.sha256Hex(request.token().trim());
        InvitationEntity invitation = invitationRepository.findByTokenHash(hash)
                .orElseThrow(() -> new UnauthorizedException("Invalid invitation token"));

        if (invitation.getStatus() != InvitationEntity.Status.PENDING) {
            throw new UnauthorizedException("Invitation is no longer active");
        }
        if (invitation.getExpiresAt().isBefore(Instant.now())) {
            invitation.setStatus(InvitationEntity.Status.EXPIRED);
            invitationRepository.save(invitation);
            throw new UnauthorizedException("Invitation has expired");
        }

        UserEntity user = findUserOrThrow(userId);
        if (!user.getEmail().equalsIgnoreCase(invitation.getEmail())) {
            throw new ForbiddenException("Invitation was issued for a different email address");
        }

        OrganizationEntity org = invitation.getOrganization();
        boolean scopedDown = invitation.getWorkspace() != null || invitation.getProject() != null;
        Role orgRole = scopedDown ? Role.VIEWER : invitation.getRole();
        ensureOrganizationMembership(org, user, orgRole);

        if (invitation.getWorkspace() != null) {
            Role wsRole = invitation.getProject() != null ? Role.VIEWER : invitation.getRole();
            ensureWorkspaceMembership(invitation.getWorkspace(), user, wsRole);
        }
        if (invitation.getProject() != null) {
            ensureProjectMembership(invitation.getProject(), user, invitation.getRole());
        }

        invitation.setStatus(InvitationEntity.Status.ACCEPTED);
        InvitationEntity saved = invitationRepository.save(invitation);

        activityLogService.record(
                org.getId(),
                invitation.getProject() != null ? invitation.getProject().getId() : null,
                null,
                user,
                "INVITATION_ACCEPTED",
                "INVITATION",
                saved.getId(),
                Map.of("email", user.getEmail(), "role", invitation.getRole().name())
        );
        return TenantMapper.toInvitationDto(saved, null);
    }

    private void ensureOrganizationMembership(OrganizationEntity org, UserEntity user, Role role) {
        OrganizationMemberEntity member = organizationMemberRepository
                .findByOrganizationIdAndUserId(org.getId(), user.getId())
                .orElseGet(() -> {
                    OrganizationMemberEntity created = new OrganizationMemberEntity();
                    created.setOrganization(org);
                    created.setUser(user);
                    created.setRole(role);
                    return created;
                });
        if (role.level() > member.getRole().level()) {
            member.setRole(role);
        }
        organizationMemberRepository.save(member);
    }

    private void ensureWorkspaceMembership(WorkspaceEntity ws, UserEntity user, Role role) {
        WorkspaceMemberEntity member = workspaceMemberRepository
                .findByWorkspaceIdAndUserId(ws.getId(), user.getId())
                .orElseGet(() -> {
                    WorkspaceMemberEntity created = new WorkspaceMemberEntity();
                    created.setWorkspace(ws);
                    created.setUser(user);
                    created.setRole(role);
                    return created;
                });
        if (role.level() > member.getRole().level()) {
            member.setRole(role);
        }
        workspaceMemberRepository.save(member);
    }

    private void ensureProjectMembership(ProjectEntity project, UserEntity user, Role role) {
        ProjectMemberEntity member = projectMemberRepository
                .findByProjectIdAndUserId(project.getId(), user.getId())
                .orElseGet(() -> {
                    ProjectMemberEntity created = new ProjectMemberEntity();
                    created.setProject(project);
                    created.setUser(user);
                    created.setRole(role);
                    return created;
                });
        if (role.level() > member.getRole().level()) {
            member.setRole(role);
        }
        projectMemberRepository.save(member);
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }
}
