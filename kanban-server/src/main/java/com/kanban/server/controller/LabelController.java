package com.kanban.server.controller;

import com.kanban.common.dto.CreateLabelRequest;
import com.kanban.common.dto.LabelDto;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.TaskSubresourceService;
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
 * REST endpoints for project-scoped labels.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/labels")
public class LabelController {

    private final TaskSubresourceService subresourceService;

    public LabelController(TaskSubresourceService subresourceService) {
        this.subresourceService = subresourceService;
    }

    @GetMapping
    public ResponseEntity<List<LabelDto>> listLabels(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return ResponseEntity.ok(subresourceService.listLabels(PrincipalUtil.requireUserId(principal), projectId));
    }

    @PostMapping
    public ResponseEntity<LabelDto> createLabel(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody CreateLabelRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(subresourceService.createLabel(PrincipalUtil.requireUserId(principal), projectId, request));
    }

    @DeleteMapping("/{labelId}")
    public ResponseEntity<Void> deleteLabel(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long labelId
    ) {
        subresourceService.deleteLabel(PrincipalUtil.requireUserId(principal), projectId, labelId);
        return ResponseEntity.noContent().build();
    }
}
