package com.kanban.server.controller;

import com.kanban.common.dto.ActivityLogDto;
import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.DuplicateProjectRequest;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.UpdateProjectRequest;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.ActivityLogService;
import com.kanban.server.service.ProjectPresenceTracker;
import com.kanban.server.service.ProjectService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for projects, templates, duplication, archiving, memberships, and activity history.
 */
@RestController
@RequestMapping("/api/v1")
public class ProjectController {

    private final ProjectService projectService;
    private final ActivityLogService activityLogService;
    private final ProjectPresenceTracker projectPresenceTracker;

    public ProjectController(
            ProjectService projectService,
            ActivityLogService activityLogService,
            ProjectPresenceTracker projectPresenceTracker
    ) {
        this.projectService = projectService;
        this.activityLogService = activityLogService;
        this.projectPresenceTracker = projectPresenceTracker;
    }

    @PostMapping("/workspaces/{workspaceId}/projects")
    public ResponseEntity<ProjectDto> createProject(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workspaceId,
            @Valid @RequestBody CreateProjectRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(projectService.createProject(PrincipalUtil.requireUserId(principal), workspaceId, request));
    }

    @GetMapping("/workspaces/{workspaceId}/projects")
    public ResponseEntity<List<ProjectDto>> listProjects(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workspaceId,
            @RequestParam(defaultValue = "false") boolean includeArchived
    ) {
        return ResponseEntity.ok(projectService.listProjects(
                PrincipalUtil.requireUserId(principal), workspaceId, includeArchived));
    }

    @GetMapping("/projects/{projectId}")
    public ResponseEntity<ProjectDto> getProject(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return ResponseEntity.ok(projectService.getProject(PrincipalUtil.requireUserId(principal), projectId));
    }

    @PutMapping("/projects/{projectId}")
    public ResponseEntity<ProjectDto> updateProject(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody UpdateProjectRequest request
    ) {
        return ResponseEntity.ok(projectService.updateProject(
                PrincipalUtil.requireUserId(principal), projectId, request));
    }

    @PostMapping("/projects/{projectId}/archive")
    public ResponseEntity<ProjectDto> archiveProject(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return ResponseEntity.ok(projectService.setArchived(
                PrincipalUtil.requireUserId(principal), projectId, true));
    }

    @PostMapping("/projects/{projectId}/restore")
    public ResponseEntity<ProjectDto> restoreProject(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return ResponseEntity.ok(projectService.setArchived(
                PrincipalUtil.requireUserId(principal), projectId, false));
    }

    @PostMapping("/projects/{projectId}/duplicate")
    public ResponseEntity<ProjectDto> duplicateProject(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody DuplicateProjectRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(projectService.duplicateProject(PrincipalUtil.requireUserId(principal), projectId, request));
    }

    @GetMapping("/projects/{projectId}/members")
    public ResponseEntity<List<MemberDto>> listMembers(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return ResponseEntity.ok(projectService.listMembers(PrincipalUtil.requireUserId(principal), projectId));
    }

    @PutMapping("/projects/{projectId}/members")
    public ResponseEntity<MemberDto> assignMemberRole(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody AssignMemberRoleRequest request
    ) {
        return ResponseEntity.ok(projectService.assignMemberRole(
                PrincipalUtil.requireUserId(principal), projectId, request));
    }

    @DeleteMapping("/projects/{projectId}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long userId
    ) {
        projectService.removeMember(PrincipalUtil.requireUserId(principal), projectId, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/projects/{projectId}/activity")
    public ResponseEntity<List<ActivityLogDto>> listActivity(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return ResponseEntity.ok(activityLogService.listProjectActivity(
                PrincipalUtil.requireUserId(principal), projectId, page, size));
    }

    @GetMapping("/projects/{projectId}/presence")
    public ResponseEntity<List<String>> listPresence(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        projectService.getProject(PrincipalUtil.requireUserId(principal), projectId);
        return ResponseEntity.ok(projectPresenceTracker.getActiveUsernames(projectId));
    }
}
