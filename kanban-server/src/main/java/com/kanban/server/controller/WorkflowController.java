package com.kanban.server.controller;

import com.kanban.common.dto.CreateWorkflowRequest;
import com.kanban.common.dto.CreateWorkflowStatusRequest;
import com.kanban.common.dto.CreateWorkflowTransitionRequest;
import com.kanban.common.dto.WorkflowDto;
import com.kanban.common.dto.WorkflowStatusDto;
import com.kanban.common.dto.WorkflowTransitionDto;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.WorkflowService;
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
 * REST endpoints for custom workflows, statuses, and transition rules.
 */
@RestController
@RequestMapping("/api/v1")
public class WorkflowController {

    private final WorkflowService workflowService;

    public WorkflowController(WorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @PostMapping("/projects/{projectId}/workflows")
    public ResponseEntity<WorkflowDto> createWorkflow(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody CreateWorkflowRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workflowService.createWorkflow(PrincipalUtil.requireUserId(principal), projectId, request));
    }

    @PostMapping("/projects/{projectId}/workflows/default")
    public ResponseEntity<WorkflowDto> createDefaultWorkflow(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workflowService.createDefaultWorkflow(PrincipalUtil.requireUserId(principal), projectId));
    }

    @GetMapping("/projects/{projectId}/workflows")
    public ResponseEntity<List<WorkflowDto>> listProjectWorkflows(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return ResponseEntity.ok(workflowService.listProjectWorkflows(
                PrincipalUtil.requireUserId(principal), projectId));
    }

    @GetMapping("/workflows/{workflowId}")
    public ResponseEntity<WorkflowDto> getWorkflow(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workflowId
    ) {
        return ResponseEntity.ok(workflowService.getWorkflow(PrincipalUtil.requireUserId(principal), workflowId));
    }

    @PostMapping("/workflows/{workflowId}/statuses")
    public ResponseEntity<WorkflowStatusDto> addStatus(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workflowId,
            @Valid @RequestBody CreateWorkflowStatusRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workflowService.addStatus(PrincipalUtil.requireUserId(principal), workflowId, request));
    }

    @DeleteMapping("/workflows/{workflowId}/statuses/{statusId}")
    public ResponseEntity<Void> deleteStatus(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workflowId,
            @PathVariable Long statusId
    ) {
        workflowService.deleteStatus(PrincipalUtil.requireUserId(principal), workflowId, statusId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/workflows/{workflowId}/transitions")
    public ResponseEntity<WorkflowTransitionDto> addTransition(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workflowId,
            @Valid @RequestBody CreateWorkflowTransitionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workflowService.addTransition(PrincipalUtil.requireUserId(principal), workflowId, request));
    }

    @DeleteMapping("/workflows/{workflowId}/transitions/{transitionId}")
    public ResponseEntity<Void> deleteTransition(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long workflowId,
            @PathVariable Long transitionId
    ) {
        workflowService.deleteTransition(PrincipalUtil.requireUserId(principal), workflowId, transitionId);
        return ResponseEntity.noContent().build();
    }
}
