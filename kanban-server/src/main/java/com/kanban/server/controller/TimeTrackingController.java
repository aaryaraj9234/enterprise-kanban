package com.kanban.server.controller;

import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.TimeEntryDto;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.TimeTrackingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * REST endpoints for task timers, manual work logs, and personal timesheets.
 */
@RestController
@RequestMapping("/api/v1")
public class TimeTrackingController {

    private final TimeTrackingService timeTrackingService;

    public TimeTrackingController(TimeTrackingService timeTrackingService) {
        this.timeTrackingService = timeTrackingService;
    }

    @PostMapping("/tasks/{taskId}/timer/start")
    public ResponseEntity<TimeEntryDto> startTimer(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(timeTrackingService.startTimer(PrincipalUtil.requireUserId(principal), taskId));
    }

    @PostMapping("/tasks/{taskId}/timer/stop")
    public ResponseEntity<TimeEntryDto> stopTimer(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(timeTrackingService.stopTimer(PrincipalUtil.requireUserId(principal), taskId));
    }

    @PostMapping("/tasks/{taskId}/time-entries")
    public ResponseEntity<TimeEntryDto> logManual(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @Valid @RequestBody ManualTimeEntryRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(timeTrackingService.logManual(PrincipalUtil.requireUserId(principal), taskId, request));
    }

    @GetMapping("/tasks/{taskId}/time-entries")
    public ResponseEntity<List<TimeEntryDto>> listTaskEntries(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(timeTrackingService.listTaskEntries(PrincipalUtil.requireUserId(principal), taskId));
    }

    @GetMapping("/timesheets/me")
    public ResponseEntity<List<TimeEntryDto>> getMyTimesheet(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return ResponseEntity.ok(timeTrackingService.getMyTimesheet(PrincipalUtil.requireUserId(principal), from, to));
    }
}
