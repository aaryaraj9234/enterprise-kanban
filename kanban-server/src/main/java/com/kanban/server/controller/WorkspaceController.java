package com.kanban.server.controller;

import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.UpdateWorkspaceRequest;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.WorkspaceService;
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
 * REST endpoints for workspace creation, switching, archiving, and membership management.
 */
@RestController
@RequestMapping("/api/v1")
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    public WorkspaceController(WorkspaceService workspaceService) {
        this.workspaceService = workspaceService;
    }

    @PostMapping("/organizations/{orgId}/workspaces")
    public ResponseEntity<WorkspaceDto> createWorkspace(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @Valid @RequestBody CreateWorkspaceRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workspaceService.createWorkspace(PrincipalUtil.requireUserId(principal), orgId, request));
    }

    @GetMapping("/organizations/{orgId}/workspaces")
    public ResponseEntity<List<WorkspaceDto>> listWorkspaces(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @RequestParam(defaultValue = "false") boolean includeArchived
    ) {
        return ResponseEntity.ok(workspaceService.listWorkspaces(
                PrincipalUtil.requireUserId(principal), orgId, includeArchived));
    }

    @GetMapping("/workspaces/{workspaceId}")
    public ResponseEntity<WorkspaceDto> getWorkspace(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workspaceId
    ) {
        return ResponseEntity.ok(workspaceService.getWorkspace(PrincipalUtil.requireUserId(principal), workspaceId));
    }

    @PutMapping("/workspaces/{workspaceId}")
    public ResponseEntity<WorkspaceDto> updateWorkspace(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workspaceId,
            @Valid @RequestBody UpdateWorkspaceRequest request
    ) {
        return ResponseEntity.ok(workspaceService.updateWorkspace(
                PrincipalUtil.requireUserId(principal), workspaceId, request));
    }

    @PostMapping("/workspaces/{workspaceId}/archive")
    public ResponseEntity<WorkspaceDto> archiveWorkspace(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workspaceId
    ) {
        return ResponseEntity.ok(workspaceService.setArchived(
                PrincipalUtil.requireUserId(principal), workspaceId, true));
    }

    @PostMapping("/workspaces/{workspaceId}/restore")
    public ResponseEntity<WorkspaceDto> restoreWorkspace(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workspaceId
    ) {
        return ResponseEntity.ok(workspaceService.setArchived(
                PrincipalUtil.requireUserId(principal), workspaceId, false));
    }

    @GetMapping("/workspaces/{workspaceId}/members")
    public ResponseEntity<List<MemberDto>> listMembers(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workspaceId
    ) {
        return ResponseEntity.ok(workspaceService.listMembers(PrincipalUtil.requireUserId(principal), workspaceId));
    }

    @PutMapping("/workspaces/{workspaceId}/members")
    public ResponseEntity<MemberDto> assignMemberRole(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workspaceId,
            @Valid @RequestBody AssignMemberRoleRequest request
    ) {
        return ResponseEntity.ok(workspaceService.assignMemberRole(
                PrincipalUtil.requireUserId(principal), workspaceId, request));
    }

    @DeleteMapping("/workspaces/{workspaceId}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workspaceId,
            @PathVariable Long userId
    ) {
        workspaceService.removeMember(PrincipalUtil.requireUserId(principal), workspaceId, userId);
        return ResponseEntity.noContent().build();
    }
}
