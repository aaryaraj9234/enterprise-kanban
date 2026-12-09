package com.kanban.server.controller;

import com.kanban.common.dto.BulkTaskActionRequest;
import com.kanban.common.dto.ChecklistDto;
import com.kanban.common.dto.ChecklistItemDto;
import com.kanban.common.dto.CreateChecklistItemRequest;
import com.kanban.common.dto.CreateChecklistRequest;
import com.kanban.common.dto.CreateSubtaskRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.SubtaskDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.UpdateSubtaskRequest;
import com.kanban.common.dto.UpdateTaskRequest;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.TaskService;
import com.kanban.server.service.TaskSubresourceService;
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
 * REST endpoints for tasks, workflow-validated task moves, bulk actions, subtasks, and checklists.
 */
@RestController
@RequestMapping("/api/v1")
public class TaskController {

    private final TaskService taskService;
    private final TaskSubresourceService subresourceService;

    public TaskController(TaskService taskService, TaskSubresourceService subresourceService) {
        this.taskService = taskService;
        this.subresourceService = subresourceService;
    }

    @PostMapping("/boards/{boardId}/tasks")
    public ResponseEntity<TaskDto> createTask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long boardId,
            @Valid @RequestBody CreateTaskRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(taskService.createTask(PrincipalUtil.requireUserId(principal), boardId, request));
    }

    @GetMapping("/boards/{boardId}/tasks")
    public ResponseEntity<List<TaskDto>> listBoardTasks(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long boardId,
            @RequestParam(defaultValue = "false") boolean includeArchived
    ) {
        return ResponseEntity.ok(taskService.listBoardTasks(
                PrincipalUtil.requireUserId(principal), boardId, includeArchived));
    }

    @GetMapping("/tasks/{taskId}")
    public ResponseEntity<TaskDto> getTask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(taskService.getTask(PrincipalUtil.requireUserId(principal), taskId));
    }

    @PutMapping("/tasks/{taskId}")
    public ResponseEntity<TaskDto> updateTask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @Valid @RequestBody UpdateTaskRequest request
    ) {
        return ResponseEntity.ok(taskService.updateTask(PrincipalUtil.requireUserId(principal), taskId, request));
    }

    @PostMapping("/tasks/{taskId}/move")
    public ResponseEntity<TaskDto> moveTask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @Valid @RequestBody MoveTaskRequest request
    ) {
        return ResponseEntity.ok(taskService.moveTask(PrincipalUtil.requireUserId(principal), taskId, request));
    }

    @PostMapping("/tasks/{taskId}/archive")
    public ResponseEntity<TaskDto> archiveTask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(taskService.setArchived(PrincipalUtil.requireUserId(principal), taskId, true));
    }

    @PostMapping("/tasks/{taskId}/restore")
    public ResponseEntity<TaskDto> restoreTask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(taskService.setArchived(PrincipalUtil.requireUserId(principal), taskId, false));
    }

    @PostMapping("/tasks/{taskId}/duplicate")
    public ResponseEntity<TaskDto> duplicateTask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(taskService.duplicateTask(PrincipalUtil.requireUserId(principal), taskId));
    }

    @PostMapping("/projects/{projectId}/tasks/bulk")
    public ResponseEntity<List<TaskDto>> bulkAction(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody BulkTaskActionRequest request
    ) {
        return ResponseEntity.ok(taskService.bulkAction(PrincipalUtil.requireUserId(principal), projectId, request));
    }

    @GetMapping("/tasks/{taskId}/subtasks")
    public ResponseEntity<List<SubtaskDto>> listSubtasks(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(subresourceService.listSubtasks(PrincipalUtil.requireUserId(principal), taskId));
    }

    @PostMapping("/tasks/{taskId}/subtasks")
    public ResponseEntity<SubtaskDto> createSubtask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @Valid @RequestBody CreateSubtaskRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(subresourceService.createSubtask(PrincipalUtil.requireUserId(principal), taskId, request));
    }

    @PutMapping("/tasks/{taskId}/subtasks/{subtaskId}")
    public ResponseEntity<SubtaskDto> updateSubtask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @PathVariable Long subtaskId,
            @Valid @RequestBody UpdateSubtaskRequest request
    ) {
        return ResponseEntity.ok(subresourceService.updateSubtask(
                PrincipalUtil.requireUserId(principal), taskId, subtaskId, request));
    }

    @DeleteMapping("/tasks/{taskId}/subtasks/{subtaskId}")
    public ResponseEntity<Void> deleteSubtask(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @PathVariable Long subtaskId
    ) {
        subresourceService.deleteSubtask(PrincipalUtil.requireUserId(principal), taskId, subtaskId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tasks/{taskId}/checklists")
    public ResponseEntity<List<ChecklistDto>> listChecklists(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(subresourceService.listChecklists(PrincipalUtil.requireUserId(principal), taskId));
    }

    @PostMapping("/tasks/{taskId}/checklists")
    public ResponseEntity<ChecklistDto> createChecklist(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @Valid @RequestBody CreateChecklistRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(subresourceService.createChecklist(PrincipalUtil.requireUserId(principal), taskId, request));
    }

    @PostMapping("/tasks/{taskId}/checklists/{checklistId}/items")
    public ResponseEntity<ChecklistItemDto> addChecklistItem(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @PathVariable Long checklistId,
            @Valid @RequestBody CreateChecklistItemRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(subresourceService.addChecklistItem(
                        PrincipalUtil.requireUserId(principal), taskId, checklistId, request));
    }

    @PostMapping("/tasks/{taskId}/checklists/{checklistId}/items/{itemId}/toggle")
    public ResponseEntity<ChecklistItemDto> setChecklistItemCompleted(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @PathVariable Long checklistId,
            @PathVariable Long itemId,
            @RequestParam boolean completed
    ) {
        return ResponseEntity.ok(subresourceService.setChecklistItemCompleted(
                PrincipalUtil.requireUserId(principal), taskId, checklistId, itemId, completed));
    }
}
