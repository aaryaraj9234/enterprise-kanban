package com.kanban.server.service;

import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.DuplicateProjectRequest;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.UpdateProjectRequest;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.TenantMapper;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.ProjectMemberEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.model.WorkspaceEntity;
import com.kanban.server.repository.ProjectMemberRepository;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.repository.WorkspaceRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages projects, templates, duplication, archiving, and project memberships.
 */
@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ActivityLogService activityLogService;

    public ProjectService(
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            WorkspaceRepository workspaceRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator,
            ActivityLogService activityLogService
    ) {
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public ProjectDto createProject(Long actorId, Long workspaceId, CreateProjectRequest request) {
        permissionEvaluator.requireWorkspaceRole(actorId, workspaceId, Role.PROJECT_MANAGER);
        WorkspaceEntity ws = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
        UserEntity actor = findUserOrThrow(actorId);

        String key = request.projectKey().trim().toUpperCase(Locale.ROOT);
        if (projectRepository.existsByWorkspaceIdAndProjectKeyIgnoreCase(workspaceId, key)) {
            throw new ConflictException("Project key already exists in this workspace");
        }
        validateDates(request.startDate(), request.dueDate());

        UserEntity manager = request.managerId() != null ? findUserOrThrow(request.managerId()) : actor;

        ProjectEntity project = new ProjectEntity();
        project.setWorkspace(ws);
        project.setProjectKey(key);
        project.setName(request.name().trim());
        project.setDescription(trimOrNull(request.description()));
        project.setGoal(trimOrNull(request.goal()));
        project.setManager(manager);
        project.setStartDate(request.startDate());
        project.setDueDate(request.dueDate());
        project.setProgressPercent(BigDecimal.ZERO);
        project.setTemplate(request.template());

        ProjectEntity saved = projectRepository.save(project);
        addProjectMemberIfAbsent(saved, actor, Role.PROJECT_MANAGER);
        if (!manager.getId().equals(actor.getId())) {
            addProjectMemberIfAbsent(saved, manager, Role.PROJECT_MANAGER);
        }

        activityLogService.record(
                ws.getOrganization().getId(), saved.getId(), null, actor,
                "PROJECT_CREATED", "PROJECT", saved.getId(),
                Map.of("projectKey", saved.getProjectKey(), "name", saved.getName())
        );
        return TenantMapper.toProjectDto(saved);
    }

    @Transactional(readOnly = true)
    public List<ProjectDto> listProjects(Long userId, Long workspaceId, boolean includeArchived) {
        permissionEvaluator.requireWorkspaceRole(userId, workspaceId, Role.VIEWER);
        List<ProjectEntity> all = includeArchived
                ? projectRepository.findAllByWorkspaceIdOrderByNameAsc(workspaceId)
                : projectRepository.findAllByWorkspaceIdAndArchivedFalseOrderByNameAsc(workspaceId);
        return all.stream()
                .filter(p -> permissionEvaluator.resolveProjectRole(userId, p).isPresent())
                .map(TenantMapper::toProjectDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProjectDto getProject(Long userId, Long projectId) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        return TenantMapper.toProjectDto(findProjectOrThrow(projectId));
    }

    @Transactional
    public ProjectDto updateProject(Long actorId, Long projectId, UpdateProjectRequest request) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.PROJECT_MANAGER);
        ProjectEntity project = findProjectOrThrow(projectId);
        if (request.version() != null && !request.version().equals(project.getVersion())) {
            throw new ConflictException("Project was modified concurrently. Refresh and retry.");
        }
        validateDates(request.startDate(), request.dueDate());

        project.setName(request.name().trim());
        project.setDescription(trimOrNull(request.description()));
        project.setGoal(trimOrNull(request.goal()));
        project.setManager(request.managerId() != null ? findUserOrThrow(request.managerId()) : project.getManager());
        project.setStartDate(request.startDate());
        project.setDueDate(request.dueDate());
        if (request.progressPercent() != null) {
            project.setProgressPercent(request.progressPercent());
        }
        project.setTemplate(request.template());

        ProjectEntity saved = projectRepository.saveAndFlush(project);
        activityLogService.record(
                project.getWorkspace().getOrganization().getId(), saved.getId(), null, findUserOrThrow(actorId),
                "PROJECT_UPDATED", "PROJECT", saved.getId(),
                Map.of("name", saved.getName())
        );
        return TenantMapper.toProjectDto(saved);
    }

    @Transactional
    public ProjectDto setArchived(Long actorId, Long projectId, boolean archived) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.PROJECT_MANAGER);
        ProjectEntity project = findProjectOrThrow(projectId);
        project.setArchived(archived);
        ProjectEntity saved = projectRepository.saveAndFlush(project);

        activityLogService.record(
                project.getWorkspace().getOrganization().getId(), saved.getId(), null, findUserOrThrow(actorId),
                archived ? "PROJECT_ARCHIVED" : "PROJECT_RESTORED", "PROJECT", saved.getId(),
                Map.of("archived", archived)
        );
        return TenantMapper.toProjectDto(saved);
    }

    @Transactional
    public ProjectDto duplicateProject(Long actorId, Long sourceProjectId, DuplicateProjectRequest request) {
        permissionEvaluator.requireProjectRole(actorId, sourceProjectId, Role.PROJECT_MANAGER);
        ProjectEntity source = findProjectOrThrow(sourceProjectId);
        WorkspaceEntity ws = source.getWorkspace();
        permissionEvaluator.requireWorkspaceRole(actorId, ws.getId(), Role.PROJECT_MANAGER);

        String newKey = request.projectKey().trim().toUpperCase(Locale.ROOT);
        if (projectRepository.existsByWorkspaceIdAndProjectKeyIgnoreCase(ws.getId(), newKey)) {
            throw new ConflictException("Project key already exists in this workspace");
        }

        UserEntity actor = findUserOrThrow(actorId);
        ProjectEntity copy = new ProjectEntity();
        copy.setWorkspace(ws);
        copy.setProjectKey(newKey);
        copy.setName(request.name().trim());
        copy.setDescription(source.getDescription());
        copy.setGoal(source.getGoal());
        copy.setManager(source.getManager() != null ? source.getManager() : actor);
        copy.setStartDate(source.getStartDate());
        copy.setDueDate(source.getDueDate());
        copy.setProgressPercent(BigDecimal.ZERO);
        copy.setTemplate(false);

        ProjectEntity saved = projectRepository.save(copy);
        addProjectMemberIfAbsent(saved, actor, Role.PROJECT_MANAGER);

        activityLogService.record(
                ws.getOrganization().getId(), saved.getId(), null, actor,
                "PROJECT_DUPLICATED", "PROJECT", saved.getId(),
                Map.of("sourceProjectId", source.getId(), "projectKey", saved.getProjectKey())
        );
        return TenantMapper.toProjectDto(saved);
    }

    @Transactional(readOnly = true)
    public List<MemberDto> listMembers(Long userId, Long projectId) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        return projectMemberRepository.findAllByProjectIdOrderByJoinedAtAsc(projectId)
                .stream()
                .map(TenantMapper::toMemberDto)
                .toList();
    }

    @Transactional
    public MemberDto assignMemberRole(Long actorId, Long projectId, AssignMemberRoleRequest request) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.PROJECT_MANAGER);
        ProjectEntity project = findProjectOrThrow(projectId);
        UserEntity target = findUserOrThrow(request.userId());

        ProjectMemberEntity member = projectMemberRepository
                .findByProjectIdAndUserId(projectId, target.getId())
                .orElseGet(() -> {
                    ProjectMemberEntity created = new ProjectMemberEntity();
                    created.setProject(project);
                    created.setUser(target);
                    return created;
                });
        member.setRole(request.role());
        ProjectMemberEntity saved = projectMemberRepository.save(member);

        activityLogService.record(
                project.getWorkspace().getOrganization().getId(), projectId, null, findUserOrThrow(actorId),
                "PROJECT_MEMBER_UPDATED", "PROJECT", projectId,
                Map.of("username", target.getUsername(), "role", request.role().name())
        );
        return TenantMapper.toMemberDto(saved);
    }

    @Transactional
    public void removeMember(Long actorId, Long projectId, Long targetUserId) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.PROJECT_MANAGER);
        ProjectEntity project = findProjectOrThrow(projectId);
        projectMemberRepository.deleteByProjectIdAndUserId(projectId, targetUserId);
        activityLogService.record(
                project.getWorkspace().getOrganization().getId(), projectId, null, findUserOrThrow(actorId),
                "PROJECT_MEMBER_REMOVED", "PROJECT", projectId,
                Map.of("userId", targetUserId)
        );
    }

    private void addProjectMemberIfAbsent(ProjectEntity project, UserEntity user, Role role) {
        if (projectMemberRepository.findByProjectIdAndUserId(project.getId(), user.getId()).isEmpty()) {
            ProjectMemberEntity member = new ProjectMemberEntity();
            member.setProject(project);
            member.setUser(user);
            member.setRole(role);
            projectMemberRepository.save(member);
        }
    }

    private void validateDates(LocalDate startDate, LocalDate dueDate) {
        if (startDate != null && dueDate != null && dueDate.isBefore(startDate)) {
            throw new IllegalArgumentException("Due date must not be earlier than start date");
        }
    }

    private ProjectEntity findProjectOrThrow(Long projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }

    private String trimOrNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
