package com.kanban.server.controller;

import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardColumnRequest;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.DuplicateBoardRequest;
import com.kanban.common.dto.ReorderBoardColumnsRequest;
import com.kanban.common.dto.UpdateBoardColumnRequest;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.BoardService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
 * REST endpoints for Kanban boards, columns, column ordering, WIP limits, duplication, and archiving.
 */
@RestController
@RequestMapping("/api/v1")
public class BoardController {

    private final BoardService boardService;

    public BoardController(BoardService boardService) {
        this.boardService = boardService;
    }

    @PostMapping("/projects/{projectId}/boards")
    public ResponseEntity<BoardDto> createBoard(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody CreateBoardRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(boardService.createBoard(PrincipalUtil.requireUserId(principal), projectId, request));
    }

    @GetMapping("/projects/{projectId}/boards")
    public ResponseEntity<List<BoardDto>> listBoards(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @RequestParam(defaultValue = "false") boolean includeArchived
    ) {
        return ResponseEntity.ok(boardService.listBoards(
                PrincipalUtil.requireUserId(principal), projectId, includeArchived));
    }

    @GetMapping("/boards/{boardId}")
    public ResponseEntity<BoardDto> getBoard(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long boardId
    ) {
        return ResponseEntity.ok(boardService.getBoard(PrincipalUtil.requireUserId(principal), boardId));
    }

    @PostMapping("/boards/{boardId}/columns")
    public ResponseEntity<BoardColumnDto> addColumn(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long boardId,
            @Valid @RequestBody CreateBoardColumnRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(boardService.addColumn(PrincipalUtil.requireUserId(principal), boardId, request));
    }

    @PutMapping("/boards/{boardId}/columns/{columnId}")
    public ResponseEntity<BoardColumnDto> updateColumn(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long boardId,
            @PathVariable Long columnId,
            @Valid @RequestBody UpdateBoardColumnRequest request
    ) {
        return ResponseEntity.ok(boardService.updateColumn(
                PrincipalUtil.requireUserId(principal), boardId, columnId, request));
    }

    @PutMapping("/boards/{boardId}/columns/reorder")
    public ResponseEntity<BoardDto> reorderColumns(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long boardId,
            @Valid @RequestBody ReorderBoardColumnsRequest request
    ) {
        return ResponseEntity.ok(boardService.reorderColumns(
                PrincipalUtil.requireUserId(principal), boardId, request));
    }

    @PostMapping("/boards/{boardId}/archive")
    public ResponseEntity<BoardDto> archiveBoard(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long boardId
    ) {
        return ResponseEntity.ok(boardService.setArchived(PrincipalUtil.requireUserId(principal), boardId, true));
    }

    @PostMapping("/boards/{boardId}/restore")
    public ResponseEntity<BoardDto> restoreBoard(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long boardId
    ) {
        return ResponseEntity.ok(boardService.setArchived(PrincipalUtil.requireUserId(principal), boardId, false));
    }

    @PostMapping("/boards/{boardId}/duplicate")
    public ResponseEntity<BoardDto> duplicateBoard(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long boardId,
            @Valid @RequestBody DuplicateBoardRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(boardService.duplicateBoard(PrincipalUtil.requireUserId(principal), boardId, request));
    }
}
