package com.kanban.server.controller;

import com.kanban.common.dto.AcceptInvitationRequest;
import com.kanban.common.dto.CreateInvitationRequest;
import com.kanban.common.dto.InvitationDto;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.InvitationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for tokenized member invitations.
 */
@RestController
@RequestMapping("/api/v1")
public class InvitationController {

    private final InvitationService invitationService;

    public InvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @PostMapping("/organizations/{orgId}/invitations")
    public ResponseEntity<InvitationDto> createInvitation(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @Valid @RequestBody CreateInvitationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(invitationService.createInvitation(PrincipalUtil.requireUserId(principal), orgId, request));
    }

    @GetMapping("/organizations/{orgId}/invitations")
    public ResponseEntity<List<InvitationDto>> listInvitations(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId
    ) {
        return ResponseEntity.ok(invitationService.listInvitations(PrincipalUtil.requireUserId(principal), orgId));
    }

    @DeleteMapping("/organizations/{orgId}/invitations/{invitationId}")
    public ResponseEntity<Void> revokeInvitation(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long orgId,
            @PathVariable Long invitationId
    ) {
        invitationService.revokeInvitation(PrincipalUtil.requireUserId(principal), orgId, invitationId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invitations/accept")
    public ResponseEntity<InvitationDto> acceptInvitation(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @Valid @RequestBody AcceptInvitationRequest request
    ) {
        return ResponseEntity.ok(invitationService.acceptInvitation(PrincipalUtil.requireUserId(principal), request));
    }
}
