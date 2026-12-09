package com.kanban.server.controller;

import com.kanban.common.dto.SyncOperationDto;
import com.kanban.common.dto.SyncResultDto;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.SyncService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoint for replaying queued offline client mutations on reconnection.
 */
@RestController
@RequestMapping("/api/v1/sync")
public class SyncController {

    private final SyncService syncService;

    public SyncController(SyncService syncService) {
        this.syncService = syncService;
    }

    @PostMapping("/operations")
    public ResponseEntity<List<SyncResultDto>> replayOperations(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @Valid @RequestBody List<@Valid SyncOperationDto> operations
    ) {
        return ResponseEntity.ok(syncService.replayOperations(PrincipalUtil.requireUserId(principal), operations));
    }
}
