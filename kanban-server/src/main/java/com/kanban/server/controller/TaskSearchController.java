package com.kanban.server.controller;

import com.kanban.common.dto.CreateSavedFilterRequest;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.SavedFilterDto;
import com.kanban.common.enums.TaskPriority;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.TaskSearchService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * REST endpoints for server-side dynamic task search and user saved filters.
 */
@RestController
@RequestMapping("/api/v1")
public class TaskSearchController {

    private final TaskSearchService searchService;

    public TaskSearchController(TaskSearchService searchService) {
        this.searchService = searchService;
    }

    @GetMapping("/projects/{projectId}/tasks/search")
    public ResponseEntity<PagedTaskResponse> searchProjectTasks(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) TaskPriority priority,
            @RequestParam(required = false) Long statusId,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) Long labelId,
            @RequestParam(required = false) LocalDate dueBefore,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        return ResponseEntity.ok(searchService.searchProjectTasks(
                PrincipalUtil.requireUserId(principal),
                projectId,
                query,
                priority,
                statusId,
                assigneeId,
                labelId,
                dueBefore,
                includeArchived,
                page,
                size
        ));
    }

    @PostMapping("/filters")
    public ResponseEntity<SavedFilterDto> createSavedFilter(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @Valid @RequestBody CreateSavedFilterRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(searchService.createSavedFilter(PrincipalUtil.requireUserId(principal), request));
    }

    @GetMapping("/filters")
    public ResponseEntity<List<SavedFilterDto>> listMySavedFilters(
            @AuthenticationPrincipal KanbanUserPrincipal principal
    ) {
        return ResponseEntity.ok(searchService.listMySavedFilters(PrincipalUtil.requireUserId(principal)));
    }

    @DeleteMapping("/filters/{filterId}")
    public ResponseEntity<Void> deleteSavedFilter(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long filterId
    ) {
        searchService.deleteSavedFilter(PrincipalUtil.requireUserId(principal), filterId);
        return ResponseEntity.noContent().build();
    }
}
