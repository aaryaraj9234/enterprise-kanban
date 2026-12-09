package com.kanban.server.service;

import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateTeamRequest;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.TeamDto;
import com.kanban.common.dto.UpdateOrganizationRequest;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.TenantMapper;
import com.kanban.server.model.OrganizationEntity;
import com.kanban.server.model.OrganizationMemberEntity;
import com.kanban.server.model.TeamEntity;
import com.kanban.server.model.TeamMemberEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.OrganizationMemberRepository;
import com.kanban.server.repository.OrganizationRepository;
import com.kanban.server.repository.TeamMemberRepository;
import com.kanban.server.repository.TeamRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages organizations, organization memberships, and teams with RBAC enforcement.
 */
@Service
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository organizationMemberRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ActivityLogService activityLogService;

    public OrganizationService(
            OrganizationRepository organizationRepository,
            OrganizationMemberRepository organizationMemberRepository,
            TeamRepository teamRepository,
            TeamMemberRepository teamMemberRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator,
            ActivityLogService activityLogService
    ) {
        this.organizationRepository = organizationRepository;
        this.organizationMemberRepository = organizationMemberRepository;
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public OrganizationDto createOrganization(Long actorId, CreateOrganizationRequest request) {
        UserEntity actor = findUserOrThrow(actorId);
        String name = request.name().trim();
        String slug = resolveSlug(request.slug(), name);
        if (organizationRepository.existsBySlugIgnoreCase(slug)) {
            throw new ConflictException("Organization slug is already taken");
        }

        OrganizationEntity org = new OrganizationEntity();
        org.setName(name);
        org.setSlug(slug);
        org.setSettingsJson(normalizeJson(request.settingsJson()));
        org.setCreatedBy(actor);
        OrganizationEntity saved = organizationRepository.save(org);

        OrganizationMemberEntity creatorMember = new OrganizationMemberEntity();
        creatorMember.setOrganization(saved);
        creatorMember.setUser(actor);
        creatorMember.setRole(Role.ORG_ADMIN);
        organizationMemberRepository.save(creatorMember);

        activityLogService.record(
                saved.getId(), null, null, actor,
                "ORGANIZATION_CREATED", "ORGANIZATION", saved.getId(),
                Map.of("name", saved.getName(), "slug", saved.getSlug())
        );
        return TenantMapper.toOrganizationDto(saved);
    }

    @Transactional(readOnly = true)
    public List<OrganizationDto> listMyOrganizations(Long userId) {
        List<OrganizationEntity> orgs = permissionEvaluator.isSuperAdmin(userId)
                ? organizationRepository.findAll()
                : organizationRepository.findAllByMemberUserId(userId);
        return orgs.stream().map(TenantMapper::toOrganizationDto).toList();
    }

    @Transactional(readOnly = true)
    public OrganizationDto getOrganization(Long userId, Long orgId) {
        permissionEvaluator.requireOrganizationRole(userId, orgId, Role.VIEWER);
        return TenantMapper.toOrganizationDto(findOrgOrThrow(orgId));
    }

    @Transactional
    public OrganizationDto updateOrganization(Long actorId, Long orgId, UpdateOrganizationRequest request) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        OrganizationEntity org = findOrgOrThrow(orgId);
        verifyVersion(org.getVersion(), request.version());

        org.setName(request.name().trim());
        if (request.settingsJson() != null) {
            org.setSettingsJson(normalizeJson(request.settingsJson()));
        }
        OrganizationEntity saved = organizationRepository.saveAndFlush(org);

        activityLogService.record(
                saved.getId(), null, null, findUserOrThrow(actorId),
                "ORGANIZATION_UPDATED", "ORGANIZATION", saved.getId(),
                Map.of("name", saved.getName())
        );
        return TenantMapper.toOrganizationDto(saved);
    }

    @Transactional
    public OrganizationDto setArchived(Long actorId, Long orgId, boolean archived) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        OrganizationEntity org = findOrgOrThrow(orgId);
        org.setArchived(archived);
        OrganizationEntity saved = organizationRepository.saveAndFlush(org);

        activityLogService.record(
                saved.getId(), null, null, findUserOrThrow(actorId),
                archived ? "ORGANIZATION_ARCHIVED" : "ORGANIZATION_RESTORED", "ORGANIZATION", saved.getId(),
                Map.of("archived", archived)
        );
        return TenantMapper.toOrganizationDto(saved);
    }

    @Transactional(readOnly = true)
    public List<MemberDto> listMembers(Long userId, Long orgId) {
        permissionEvaluator.requireOrganizationRole(userId, orgId, Role.VIEWER);
        return organizationMemberRepository.findAllByOrganizationIdOrderByJoinedAtAsc(orgId)
                .stream()
                .map(TenantMapper::toMemberDto)
                .toList();
    }

    @Transactional
    public MemberDto assignMemberRole(Long actorId, Long orgId, AssignMemberRoleRequest request) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        OrganizationEntity org = findOrgOrThrow(orgId);
        UserEntity target = findUserOrThrow(request.userId());

        OrganizationMemberEntity member = organizationMemberRepository
                .findByOrganizationIdAndUserId(orgId, target.getId())
                .orElseGet(() -> {
                    OrganizationMemberEntity created = new OrganizationMemberEntity();
                    created.setOrganization(org);
                    created.setUser(target);
                    return created;
                });

        if (member.getId() != null && member.getRole() == Role.ORG_ADMIN && request.role() != Role.ORG_ADMIN) {
            ensureAnotherAdminExists(orgId, target.getId());
        }
        member.setRole(request.role());
        OrganizationMemberEntity saved = organizationMemberRepository.save(member);

        activityLogService.record(
                orgId, null, null, findUserOrThrow(actorId),
                "ORG_MEMBER_UPDATED", "USER", target.getId(),
                Map.of("username", target.getUsername(), "role", request.role().name())
        );
        return TenantMapper.toMemberDto(saved);
    }

    @Transactional
    public void removeMember(Long actorId, Long orgId, Long targetUserId) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        OrganizationMemberEntity member = organizationMemberRepository
                .findByOrganizationIdAndUserId(orgId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization member not found"));
        if (member.getRole() == Role.ORG_ADMIN) {
            ensureAnotherAdminExists(orgId, targetUserId);
        }
        organizationMemberRepository.delete(member);
        activityLogService.record(
                orgId, null, null, findUserOrThrow(actorId),
                "ORG_MEMBER_REMOVED", "USER", targetUserId,
                Map.of("userId", targetUserId)
        );
    }

    @Transactional(readOnly = true)
    public List<TeamDto> listTeams(Long userId, Long orgId) {
        permissionEvaluator.requireOrganizationRole(userId, orgId, Role.VIEWER);
        return teamRepository.findAllByOrganizationIdOrderByNameAsc(orgId)
                .stream()
                .map(team -> TenantMapper.toTeamDto(team, teamMemberRepository.findAllByTeamIdOrderByAddedAtAsc(team.getId())))
                .toList();
    }

    @Transactional
    public TeamDto createTeam(Long actorId, Long orgId, CreateTeamRequest request) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        String name = request.name().trim();
        if (teamRepository.existsByOrganizationIdAndNameIgnoreCase(orgId, name)) {
            throw new ConflictException("Team with this name already exists in the organization");
        }
        TeamEntity team = new TeamEntity();
        team.setOrganization(findOrgOrThrow(orgId));
        team.setName(name);
        team.setDescription(request.description() == null ? null : request.description().trim());
        TeamEntity saved = teamRepository.save(team);

        activityLogService.record(
                orgId, null, null, findUserOrThrow(actorId),
                "TEAM_CREATED", "TEAM", saved.getId(),
                Map.of("name", saved.getName())
        );
        return TenantMapper.toTeamDto(saved, List.of());
    }

    @Transactional
    public TeamDto addTeamMember(Long actorId, Long orgId, Long teamId, Long targetUserId) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        TeamEntity team = findTeamInOrgOrThrow(teamId, orgId);
        if (organizationMemberRepository.findByOrganizationIdAndUserId(orgId, targetUserId).isEmpty()) {
            throw new IllegalArgumentException("User must be an organization member before joining a team");
        }
        UserEntity user = findUserOrThrow(targetUserId);
        if (teamMemberRepository.findByTeamIdAndUserId(teamId, targetUserId).isEmpty()) {
            TeamMemberEntity link = new TeamMemberEntity();
            link.setTeam(team);
            link.setUser(user);
            teamMemberRepository.save(link);
        }
        return TenantMapper.toTeamDto(team, teamMemberRepository.findAllByTeamIdOrderByAddedAtAsc(teamId));
    }

    @Transactional
    public TeamDto removeTeamMember(Long actorId, Long orgId, Long teamId, Long targetUserId) {
        permissionEvaluator.requireOrganizationRole(actorId, orgId, Role.ORG_ADMIN);
        TeamEntity team = findTeamInOrgOrThrow(teamId, orgId);
        teamMemberRepository.deleteByTeamIdAndUserId(teamId, targetUserId);
        return TenantMapper.toTeamDto(team, teamMemberRepository.findAllByTeamIdOrderByAddedAtAsc(teamId));
    }

    private void ensureAnotherAdminExists(Long orgId, Long excludedUserId) {
        boolean hasOtherAdmin = organizationMemberRepository.findAllByOrganizationIdOrderByJoinedAtAsc(orgId)
                .stream()
                .anyMatch(m -> !m.getUser().getId().equals(excludedUserId) && m.getRole() == Role.ORG_ADMIN);
        if (!hasOtherAdmin) {
            throw new ConflictException("Organization must retain at least one ORG_ADMIN");
        }
    }

    private TeamEntity findTeamInOrgOrThrow(Long teamId, Long orgId) {
        TeamEntity team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ResourceNotFoundException("Team not found"));
        if (!team.getOrganization().getId().equals(orgId)) {
            throw new ResourceNotFoundException("Team does not belong to this organization");
        }
        return team;
    }

    private OrganizationEntity findOrgOrThrow(Long orgId) {
        return organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }

    private void verifyVersion(Long actualVersion, Long expectedVersion) {
        if (expectedVersion != null && !expectedVersion.equals(actualVersion)) {
            throw new ConflictException("Organization was modified concurrently. Refresh and retry.");
        }
    }

    private String resolveSlug(String requestedSlug, String name) {
        if (requestedSlug != null && !requestedSlug.isBlank()) {
            return requestedSlug.trim().toLowerCase(Locale.ROOT);
        }
        String generated = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return generated.isBlank() ? "org-" + System.currentTimeMillis() : generated;
    }

    private String normalizeJson(String json) {
        return (json == null || json.isBlank()) ? null : json.trim();
    }
}
