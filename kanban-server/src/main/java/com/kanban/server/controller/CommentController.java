package com.kanban.server.controller;

import com.kanban.common.dto.CommentDto;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.UpdateCommentRequest;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.CommentService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for threaded task comments and @mention discussions.
 */
@RestController
@RequestMapping("/api/v1")
public class CommentController {

    private final CommentService commentService;

    public CommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    @GetMapping("/tasks/{taskId}/comments")
    public ResponseEntity<List<CommentDto>> listComments(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(commentService.listComments(PrincipalUtil.requireUserId(principal), taskId));
    }

    @PostMapping("/tasks/{taskId}/comments")
    public ResponseEntity<CommentDto> addComment(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @Valid @RequestBody CreateCommentRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(commentService.addComment(PrincipalUtil.requireUserId(principal), taskId, request));
    }

    @PutMapping("/comments/{commentId}")
    public ResponseEntity<CommentDto> updateComment(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long commentId,
            @Valid @RequestBody UpdateCommentRequest request
    ) {
        return ResponseEntity.ok(commentService.updateComment(
                PrincipalUtil.requireUserId(principal), commentId, request));
    }

    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<CommentDto> deleteComment(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long commentId
    ) {
        return ResponseEntity.ok(commentService.deleteComment(PrincipalUtil.requireUserId(principal), commentId));
    }
}
