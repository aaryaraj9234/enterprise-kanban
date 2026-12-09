package com.kanban.server.controller;

import com.kanban.common.dto.ActivityLogDto;
import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateTeamRequest;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.TeamDto;
import com.kanban.common.dto.UpdateOrganizationRequest;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.ActivityLogService;
import com.kanban.server.service.OrganizationService;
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
 * REST endpoints for organization lifecycle, memberships, teams, and audit activity.
 */
@RestController
@RequestMapping("/api/v1/organizations")
public class OrganizationController {

    private final OrganizationService organizationService;
    private final ActivityLogService activityLogService;

    public OrganizationController(OrganizationService organizationService, ActivityLogService activityLogService) {
        this.organizationService = organizationService;
        this.activityLogService = activityLogService;
    }

    @PostMapping
    public ResponseEntity<OrganizationDto> createOrganization(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @Valid @RequestBody CreateOrganizationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(organizationService.createOrganization(PrincipalUtil.requireUserId(principal), request));
    }

    @GetMapping
    public ResponseEntity<List<OrganizationDto>> listMyOrganizations(
            @AuthenticationPrincipal KanbanUserPrincipal principal
    ) {
        return ResponseEntity.ok(organizationService.listMyOrganizations(PrincipalUtil.requireUserId(principal)));
    }

    @GetMapping("/{orgId}")
    public ResponseEntity<OrganizationDto> getOrganization(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId
    ) {
        return ResponseEntity.ok(organizationService.getOrganization(PrincipalUtil.requireUserId(principal), orgId));
    }

    @PutMapping("/{orgId}")
    public ResponseEntity<OrganizationDto> updateOrganization(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @Valid @RequestBody UpdateOrganizationRequest request
    ) {
        return ResponseEntity.ok(organizationService.updateOrganization(
                PrincipalUtil.requireUserId(principal), orgId, request));
    }

    @PostMapping("/{orgId}/archive")
    public ResponseEntity<OrganizationDto> archiveOrganization(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId
    ) {
        return ResponseEntity.ok(organizationService.setArchived(PrincipalUtil.requireUserId(principal), orgId, true));
    }

    @PostMapping("/{orgId}/restore")
    public ResponseEntity<OrganizationDto> restoreOrganization(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId
    ) {
        return ResponseEntity.ok(organizationService.setArchived(PrincipalUtil.requireUserId(principal), orgId, false));
    }

    @GetMapping("/{orgId}/members")
    public ResponseEntity<List<MemberDto>> listMembers(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId
    ) {
        return ResponseEntity.ok(organizationService.listMembers(PrincipalUtil.requireUserId(principal), orgId));
    }

    @PutMapping("/{orgId}/members")
    public ResponseEntity<MemberDto> assignMemberRole(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @Valid @RequestBody AssignMemberRoleRequest request
    ) {
        return ResponseEntity.ok(organizationService.assignMemberRole(
                PrincipalUtil.requireUserId(principal), orgId, request));
    }

    @DeleteMapping("/{orgId}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @PathVariable Long userId
    ) {
        organizationService.removeMember(PrincipalUtil.requireUserId(principal), orgId, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{orgId}/teams")
    public ResponseEntity<List<TeamDto>> listTeams(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId
    ) {
        return ResponseEntity.ok(organizationService.listTeams(PrincipalUtil.requireUserId(principal), orgId));
    }

    @PostMapping("/{orgId}/teams")
    public ResponseEntity<TeamDto> createTeam(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @Valid @RequestBody CreateTeamRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(organizationService.createTeam(PrincipalUtil.requireUserId(principal), orgId, request));
    }

    @PostMapping("/{orgId}/teams/{teamId}/members/{userId}")
    public ResponseEntity<TeamDto> addTeamMember(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @PathVariable Long teamId,
            @PathVariable Long userId
    ) {
        return ResponseEntity.ok(organizationService.addTeamMember(
                PrincipalUtil.requireUserId(principal), orgId, teamId, userId));
    }

    @DeleteMapping("/{orgId}/teams/{teamId}/members/{userId}")
    public ResponseEntity<TeamDto> removeTeamMember(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @PathVariable Long teamId,
            @PathVariable Long userId
    ) {
        return ResponseEntity.ok(organizationService.removeTeamMember(
                PrincipalUtil.requireUserId(principal), orgId, teamId, userId));
    }

    @GetMapping("/{orgId}/activity")
    public ResponseEntity<List<ActivityLogDto>> listActivity(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return ResponseEntity.ok(activityLogService.listOrganizationActivity(
                PrincipalUtil.requireUserId(principal), orgId, page, size));
    }
}
