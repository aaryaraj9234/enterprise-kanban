package com.kanban.server.controller;

import com.kanban.common.dto.CreateDependencyRequest;
import com.kanban.common.dto.DependencyOverrideRequest;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.DependencyEngine;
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
 * REST endpoints for task dependency creation, DAG validation, graph listing, and manager overrides.
 */
@RestController
@RequestMapping("/api/v1")
public class DependencyController {

    private final DependencyEngine dependencyEngine;

    public DependencyController(DependencyEngine dependencyEngine) {
        this.dependencyEngine = dependencyEngine;
    }

    @PostMapping("/dependencies")
    public ResponseEntity<TaskDependencyDto> createDependency(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @Valid @RequestBody CreateDependencyRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(dependencyEngine.createDependency(PrincipalUtil.requireUserId(principal), request));
    }

    @GetMapping("/tasks/{taskId}/dependencies")
    public ResponseEntity<List<TaskDependencyDto>> listTaskDependencies(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(dependencyEngine.listForTask(PrincipalUtil.requireUserId(principal), taskId));
    }

    @GetMapping("/projects/{projectId}/dependencies")
    public ResponseEntity<List<TaskDependencyDto>> listProjectDependencies(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return ResponseEntity.ok(dependencyEngine.listForProject(PrincipalUtil.requireUserId(principal), projectId));
    }

    @PostMapping("/dependencies/{dependencyId}/override")
    public ResponseEntity<TaskDependencyDto> recordOverride(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long dependencyId,
            @Valid @RequestBody DependencyOverrideRequest request
    ) {
        return ResponseEntity.ok(dependencyEngine.recordOverride(
                PrincipalUtil.requireUserId(principal), dependencyId, request));
    }

    @DeleteMapping("/dependencies/{dependencyId}")
    public ResponseEntity<Void> deleteDependency(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long dependencyId
    ) {
        dependencyEngine.deleteDependency(PrincipalUtil.requireUserId(principal), dependencyId);
        return ResponseEntity.noContent().build();
    }
}
