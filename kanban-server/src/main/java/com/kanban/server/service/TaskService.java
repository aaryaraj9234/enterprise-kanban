package com.kanban.server.service;

import com.kanban.common.dto.BulkTaskActionRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.UpdateTaskRequest;
import com.kanban.common.enums.AutomationTriggerType;
import com.kanban.common.enums.NotificationType;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.TaskMapper;
import com.kanban.server.model.BoardColumnEntity;
import com.kanban.server.model.BoardEntity;
import com.kanban.server.model.LabelEntity;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.BoardColumnRepository;
import com.kanban.server.repository.BoardRepository;
import com.kanban.server.repository.ChecklistItemRepository;
import com.kanban.server.repository.LabelRepository;
import com.kanban.server.repository.SubtaskRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Manages Kanban tasks, positioning, workflow-validated moves, duplication, and bulk operations.
 */
@Service
public class TaskService {

    private static final int MAX_PARENT_DEPTH = 5;

    private final TaskRepository taskRepository;
    private final BoardRepository boardRepository;
    private final BoardColumnRepository columnRepository;
    private final LabelRepository labelRepository;
    private final UserRepository userRepository;
    private final SubtaskRepository subtaskRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final WorkflowEngine workflowEngine;
    private final DependencyEngine dependencyEngine;
    private final NotificationEngine notificationEngine;
    private final AutomationEngine automationEngine;
    private final DomainEventPublisher domainEventPublisher;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ActivityLogService activityLogService;

    public TaskService(
            TaskRepository taskRepository,
            BoardRepository boardRepository,
            BoardColumnRepository columnRepository,
            LabelRepository labelRepository,
            UserRepository userRepository,
            SubtaskRepository subtaskRepository,
            ChecklistItemRepository checklistItemRepository,
            WorkflowEngine workflowEngine,
            DependencyEngine dependencyEngine,
            NotificationEngine notificationEngine,
            AutomationEngine automationEngine,
            DomainEventPublisher domainEventPublisher,
            KanbanPermissionEvaluator permissionEvaluator,
            ActivityLogService activityLogService
    ) {
        this.taskRepository = taskRepository;
        this.boardRepository = boardRepository;
        this.columnRepository = columnRepository;
        this.labelRepository = labelRepository;
        this.userRepository = userRepository;
        this.subtaskRepository = subtaskRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.workflowEngine = workflowEngine;
        this.dependencyEngine = dependencyEngine;
        this.notificationEngine = notificationEngine;
        this.automationEngine = automationEngine;
        this.domainEventPublisher = domainEventPublisher;
        this.permissionEvaluator = permissionEvaluator;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public TaskDto createTask(Long actorId, Long boardId, CreateTaskRequest request) {
        BoardEntity board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ResourceNotFoundException("Board not found"));
        ProjectEntity project = board.getProject();
        permissionEvaluator.requireProjectRole(actorId, project.getId(), Role.DEVELOPER);
        UserEntity actor = findUserOrThrow(actorId);

        BoardColumnEntity column = resolveTargetColumn(boardId, request.columnId());
        long existingCount = taskRepository.countByColumnIdAndArchivedFalse(column.getId());
        if (column.getWipLimit() != null && existingCount >= column.getWipLimit()) {
            throw new ConflictException(
                    "Column '" + column.getName() + "' has reached its WIP limit of " + column.getWipLimit());
        }
        validateDates(request.startDate(), request.dueDate());

        TaskEntity task = new TaskEntity();
        task.setTaskKey(nextTaskKey(project));
        task.setProject(project);
        task.setBoard(board);
        task.setColumn(column);
        task.setStatus(column.getStatus());
        task.setParentTask(resolveParentTask(project.getId(), request.parentTaskId(), null));
        task.setTitle(request.title().trim());
        task.setDescription(trimOrNull(request.description()));
        task.setTaskType(request.taskType() != null ? request.taskType() : TaskType.STANDARD);
        task.setPriority(request.priority() != null ? request.priority() : TaskPriority.MEDIUM);
        task.setStartDate(request.startDate());
        task.setDueDate(request.dueDate());
        task.setEstimatedHours(request.estimatedHours());
        task.setActualHours(BigDecimal.ZERO);
        task.setPositionIndex((int) existingCount);
        task.setRecurrenceCron(validateAndTrimCron(request.recurrenceCron()));
        task.setCustomFieldsJson(normalizeJson(request.customFieldsJson()));
        task.setCreatedBy(actor);
        task.setUpdatedBy(actor);

        applyUsers(task.getAssignees(), request.assigneeIds());
        applyUsers(task.getWatchers(), request.watcherIds());
        applyLabels(task.getLabels(), project.getId(), request.labelIds());

        TaskEntity saved = taskRepository.save(task);
        notifyAssignedUsers(saved, actor, saved.getAssignees(), Set.of());
        automationEngine.fireTrigger(AutomationTriggerType.TASK_CREATED, saved, actor);
        activityLogService.record(
                project.getWorkspace().getOrganization().getId(), project.getId(), saved.getId(), actor,
                "TASK_CREATED", "TASK", saved.getId(),
                Map.of("taskKey", saved.getTaskKey(), "title", saved.getTitle())
        );
        domainEventPublisher.publishTaskEvent("TASK_CREATED", saved, actor.getUsername(), saved.getTitle());
        return toTaskDto(saved);
    }

    @Transactional(readOnly = true)
    public List<TaskDto> listBoardTasks(Long userId, Long boardId, boolean includeArchived) {
        BoardEntity board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ResourceNotFoundException("Board not found"));
        permissionEvaluator.requireProjectRole(userId, board.getProject().getId(), Role.VIEWER);

        List<TaskEntity> tasks = includeArchived
                ? taskRepository.findAllByBoardIdOrderByColumnIdAscPositionIndexAscIdAsc(boardId)
                : taskRepository.findAllByBoardIdAndArchivedFalseOrderByColumnIdAscPositionIndexAscIdAsc(boardId);
        return tasks.stream().map(this::toTaskDto).toList();
    }

    @Transactional(readOnly = true)
    public TaskDto getTask(Long userId, Long taskId) {
        TaskEntity task = findTaskWithAccess(userId, taskId, Role.VIEWER);
        return toTaskDto(task);
    }

    @Transactional
    public TaskDto updateTask(Long actorId, Long taskId, UpdateTaskRequest request) {
        TaskEntity task = findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        if (request.version() != null && !request.version().equals(task.getVersion())) {
            throw new ConflictException("Task was modified concurrently. Refresh and retry.");
        }
        validateDates(request.startDate(), request.dueDate());
        UserEntity actor = findUserOrThrow(actorId);

        task.setTitle(request.title().trim());
        task.setDescription(trimOrNull(request.description()));
        if (request.taskType() != null) {
            task.setTaskType(request.taskType());
        }
        TaskPriority previousPriority = task.getPriority();
        if (request.priority() != null) {
            task.setPriority(request.priority());
        }
        task.setStartDate(request.startDate());
        task.setDueDate(request.dueDate());
        task.setEstimatedHours(request.estimatedHours());
        task.setRecurrenceCron(validateAndTrimCron(request.recurrenceCron()));
        if (request.customFieldsJson() != null) {
            task.setCustomFieldsJson(normalizeJson(request.customFieldsJson()));
        }
        task.setUpdatedBy(actor);

        Set<Long> previousAssigneeIds = new HashSet<>();
        if (request.assigneeIds() != null) {
            task.getAssignees().forEach(u -> previousAssigneeIds.add(u.getId()));
            task.getAssignees().clear();
            applyUsers(task.getAssignees(), request.assigneeIds());
        }
        if (request.watcherIds() != null) {
            task.getWatchers().clear();
            applyUsers(task.getWatchers(), request.watcherIds());
        }
        if (request.labelIds() != null) {
            task.getLabels().clear();
            applyLabels(task.getLabels(), task.getProject().getId(), request.labelIds());
        }

        TaskEntity saved = taskRepository.saveAndFlush(task);
        if (request.assigneeIds() != null) {
            notifyAssignedUsers(saved, actor, saved.getAssignees(), previousAssigneeIds);
        }
        if (request.priority() != null && request.priority() != previousPriority) {
            automationEngine.fireTrigger(AutomationTriggerType.PRIORITY_CHANGED, saved, actor);
        }
        activityLogService.record(
                task.getProject().getWorkspace().getOrganization().getId(),
                task.getProject().getId(),
                saved.getId(),
                actor,
                "TASK_UPDATED",
                "TASK",
                saved.getId(),
                Map.of("taskKey", saved.getTaskKey(), "title", saved.getTitle())
        );
        domainEventPublisher.publishTaskEvent("TASK_UPDATED", saved, actor.getUsername(), saved.getTitle());
        return toTaskDto(saved);
    }

    @Transactional
    public TaskDto moveTask(Long actorId, Long taskId, MoveTaskRequest request) {
        TaskEntity task = findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        if (request.version() != null && !request.version().equals(task.getVersion())) {
            throw new ConflictException("Task was modified concurrently. Refresh and retry.");
        }
        Role actorRole = permissionEvaluator.requireProjectRole(actorId, task.getProject().getId(), Role.DEVELOPER);

        BoardColumnEntity targetColumn = columnRepository.findById(request.targetColumnId())
                .orElseThrow(() -> new ResourceNotFoundException("Target board column not found"));
        if (!targetColumn.getBoard().getId().equals(task.getBoard().getId())) {
            throw new IllegalArgumentException("Target column does not belong to the task's board");
        }

        boolean changingColumn = !task.getColumn().getId().equals(targetColumn.getId());
        long targetCount = taskRepository.countByColumnIdAndArchivedFalse(targetColumn.getId());
        if (changingColumn) {
            Map<String, Boolean> conditionContext = Map.of(
                    "REQUIRE_ASSIGNEE", !task.getAssignees().isEmpty(),
                    "REQUIRE_DUE_DATE", task.getDueDate() != null,
                    "REQUIRE_DESCRIPTION", task.getDescription() != null && !task.getDescription().isBlank()
            );
            workflowEngine.validateMove(
                    task.getBoard().getWorkflow().getId(),
                    task.getStatus().getId(),
                    targetColumn,
                    actorRole,
                    targetCount,
                    conditionContext
            );
            dependencyEngine.validateTaskTransition(task, targetColumn.getStatus());
        }

        UserEntity actor = findUserOrThrow(actorId);
        String previousStatus = task.getStatus().getCode();
        task.setColumn(targetColumn);
        task.setStatus(targetColumn.getStatus());
        task.setUpdatedBy(actor);

        List<TaskEntity> targetTasks = new ArrayList<>(
                taskRepository.findAllByColumnIdAndArchivedFalseOrderByPositionIndexAscIdAsc(targetColumn.getId()));
        targetTasks.removeIf(t -> t.getId().equals(task.getId()));
        int targetIndex = request.targetPositionIndex() == null
                ? targetTasks.size()
                : Math.min(Math.max(request.targetPositionIndex(), 0), targetTasks.size());
        targetTasks.add(targetIndex, task);
        for (int i = 0; i < targetTasks.size(); i++) {
            targetTasks.get(i).setPositionIndex(i);
        }
        taskRepository.saveAllAndFlush(targetTasks);
        if (changingColumn) {
            automationEngine.fireTrigger(AutomationTriggerType.TASK_MOVED, task, actor);
        }

        activityLogService.record(
                task.getProject().getWorkspace().getOrganization().getId(),
                task.getProject().getId(),
                task.getId(),
                actor,
                "TASK_MOVED",
                "TASK",
                task.getId(),
                Map.of("fromStatus", previousStatus, "toStatus", targetColumn.getStatus().getCode())
        );
        domainEventPublisher.publishTaskEvent(
                "TASK_MOVED", task, actor.getUsername(), previousStatus + " -> " + targetColumn.getStatus().getCode());
        return toTaskDto(task);
    }

    @Transactional
    public TaskDto setArchived(Long actorId, Long taskId, boolean archived) {
        TaskEntity task = findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        UserEntity actor = findUserOrThrow(actorId);
        task.setArchived(archived);
        task.setUpdatedBy(actor);
        TaskEntity saved = taskRepository.saveAndFlush(task);

        activityLogService.record(
                task.getProject().getWorkspace().getOrganization().getId(),
                task.getProject().getId(),
                saved.getId(),
                actor,
                archived ? "TASK_ARCHIVED" : "TASK_RESTORED",
                "TASK",
                saved.getId(),
                Map.of("taskKey", saved.getTaskKey(), "archived", archived)
        );
        return toTaskDto(saved);
    }

    @Transactional
    public TaskDto duplicateTask(Long actorId, Long taskId) {
        TaskEntity source = findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        UserEntity actor = findUserOrThrow(actorId);
        BoardColumnEntity col = source.getColumn();
        long count = taskRepository.countByColumnIdAndArchivedFalse(col.getId());
        if (col.getWipLimit() != null && count >= col.getWipLimit()) {
            throw new ConflictException("Column '" + col.getName() + "' has reached its WIP limit of " + col.getWipLimit());
        }

        TaskEntity copy = new TaskEntity();
        copy.setTaskKey(nextTaskKey(source.getProject()));
        copy.setProject(source.getProject());
        copy.setBoard(source.getBoard());
        copy.setColumn(col);
        copy.setStatus(source.getStatus());
        copy.setTitle(source.getTitle() + " (Copy)");
        copy.setDescription(source.getDescription());
        copy.setTaskType(source.getTaskType());
        copy.setPriority(source.getPriority());
        copy.setStartDate(source.getStartDate());
        copy.setDueDate(source.getDueDate());
        copy.setEstimatedHours(source.getEstimatedHours());
        copy.setActualHours(BigDecimal.ZERO);
        copy.setPositionIndex((int) count);
        copy.setRecurrenceCron(source.getRecurrenceCron());
        copy.setCustomFieldsJson(source.getCustomFieldsJson());
        copy.setCreatedBy(actor);
        copy.setUpdatedBy(actor);
        copy.getAssignees().addAll(source.getAssignees());
        copy.getWatchers().addAll(source.getWatchers());
        copy.getLabels().addAll(source.getLabels());

        TaskEntity saved = taskRepository.save(copy);
        return toTaskDto(saved);
    }

    @Transactional
    public List<TaskDto> bulkAction(Long actorId, Long projectId, BulkTaskActionRequest request) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.DEVELOPER);
        UserEntity actor = findUserOrThrow(actorId);
        List<TaskDto> results = new ArrayList<>();

        for (Long taskId : request.taskIds()) {
            TaskEntity task = taskRepository.findById(taskId)
                    .orElseThrow(() -> new ResourceNotFoundException("Task not found: " + taskId));
            if (!task.getProject().getId().equals(projectId)) {
                throw new IllegalArgumentException("Task " + taskId + " does not belong to this project");
            }
            switch (request.action()) {
                case ARCHIVE -> results.add(setArchived(actorId, taskId, true));
                case RESTORE -> results.add(setArchived(actorId, taskId, false));
                case SET_PRIORITY -> {
                    if (request.priority() == null) {
                        throw new IllegalArgumentException("Priority is required for SET_PRIORITY");
                    }
                    task.setPriority(request.priority());
                    task.setUpdatedBy(actor);
                    results.add(toTaskDto(taskRepository.saveAndFlush(task)));
                }
                case ASSIGN -> {
                    if (request.assigneeId() == null) {
                        throw new IllegalArgumentException("Assignee ID is required for ASSIGN");
                    }
                    UserEntity assignee = findUserOrThrow(request.assigneeId());
                    boolean added = task.getAssignees().add(assignee);
                    task.setUpdatedBy(actor);
                    TaskEntity saved = taskRepository.saveAndFlush(task);
                    if (added) {
                        notifyAssignedUsers(saved, actor, Set.of(assignee), Set.of());
                    }
                    results.add(toTaskDto(saved));
                }
                case MOVE -> {
                    if (request.targetColumnId() == null) {
                        throw new IllegalArgumentException("Target column ID is required for MOVE");
                    }
                    results.add(moveTask(actorId, taskId, new MoveTaskRequest(request.targetColumnId(), null, null)));
                }
            }
        }
        return results;
    }

    private void notifyAssignedUsers(
            TaskEntity task,
            UserEntity actor,
            Set<UserEntity> currentAssignees,
            Set<Long> previouslyAssignedIds
    ) {
        for (UserEntity assignee : currentAssignees) {
            if (!assignee.getId().equals(actor.getId()) && !previouslyAssignedIds.contains(assignee.getId())) {
                notificationEngine.notifyUser(
                        assignee,
                        NotificationType.TASK_ASSIGNED,
                        "Assigned to " + task.getTaskKey(),
                        actor.getUsername() + " assigned you to " + task.getTaskKey() + ": " + task.getTitle(),
                        "TASK",
                        task.getId()
                );
            }
        }
    }

    private BoardColumnEntity resolveTargetColumn(Long boardId, Long requestedColumnId) {
        if (requestedColumnId != null) {
            BoardColumnEntity col = columnRepository.findById(requestedColumnId)
                    .orElseThrow(() -> new ResourceNotFoundException("Board column not found"));
            if (!col.getBoard().getId().equals(boardId)) {
                throw new IllegalArgumentException("Column does not belong to this board");
            }
            return col;
        }
        List<BoardColumnEntity> cols = columnRepository.findAllByBoardIdOrderBySortOrderAsc(boardId);
        if (cols.isEmpty()) {
            throw new IllegalStateException("Board has no columns configured");
        }
        return cols.get(0);
    }

    private TaskEntity resolveParentTask(Long projectId, Long parentTaskId, Long selfId) {
        if (parentTaskId == null) {
            return null;
        }
        if (parentTaskId.equals(selfId)) {
            throw new IllegalArgumentException("Task cannot be its own parent");
        }
        TaskEntity parent = taskRepository.findById(parentTaskId)
                .orElseThrow(() -> new ResourceNotFoundException("Parent task not found"));
        if (!parent.getProject().getId().equals(projectId)) {
            throw new IllegalArgumentException("Parent task must belong to the same project");
        }
        int depth = 1;
        TaskEntity cursor = parent.getParentTask();
        while (cursor != null) {
            depth++;
            if (depth >= MAX_PARENT_DEPTH || cursor.getId().equals(selfId)) {
                throw new IllegalArgumentException("Parent task hierarchy exceeds maximum depth or introduces a cycle");
            }
            cursor = cursor.getParentTask();
        }
        return parent;
    }

    private String nextTaskKey(ProjectEntity project) {
        long seq = taskRepository.countByProjectId(project.getId()) + 1;
        String candidate = project.getProjectKey() + "-" + seq;
        while (taskRepository.existsByTaskKey(candidate)) {
            seq++;
            candidate = project.getProjectKey() + "-" + seq;
        }
        return candidate;
    }

    private void applyUsers(java.util.Set<UserEntity> target, List<Long> userIds) {
        if (userIds == null) {
            return;
        }
        for (Long uid : userIds) {
            target.add(findUserOrThrow(uid));
        }
    }

    private void applyLabels(java.util.Set<LabelEntity> target, Long projectId, List<Long> labelIds) {
        if (labelIds == null) {
            return;
        }
        for (Long lid : labelIds) {
            LabelEntity label = labelRepository.findById(lid)
                    .orElseThrow(() -> new ResourceNotFoundException("Label not found: " + lid));
            if (!label.getProject().getId().equals(projectId)) {
                throw new IllegalArgumentException("Label does not belong to this project");
            }
            target.add(label);
        }
    }

    private TaskDto toTaskDto(TaskEntity entity) {
        int subtasks = subtaskRepository.countByTaskId(entity.getId());
        int completedSubtasks = subtaskRepository.countByTaskIdAndCompletedTrue(entity.getId());
        int items = checklistItemRepository.countTotalByTaskId(entity.getId());
        int completedItems = checklistItemRepository.countCompletedByTaskId(entity.getId());
        boolean blocked = dependencyEngine.isTaskCurrentlyBlocked(entity);
        return TaskMapper.toTaskDto(entity, subtasks, completedSubtasks, items, completedItems, blocked);
    }

    private TaskEntity findTaskWithAccess(Long userId, Long taskId, Role requiredRole) {
        TaskEntity task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        permissionEvaluator.requireProjectRole(userId, task.getProject().getId(), requiredRole);
        return task;
    }

    private void validateDates(LocalDate startDate, LocalDate dueDate) {
        if (startDate != null && dueDate != null && dueDate.isBefore(startDate)) {
            throw new IllegalArgumentException("Due date must not be earlier than start date");
        }
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }

    private String validateAndTrimCron(String raw) {
        String trimmed = trimOrNull(raw);
        if (trimmed != null && !CronExpression.isValidExpression(trimmed)) {
            throw new IllegalArgumentException("Invalid recurrence cron expression: " + trimmed);
        }
        return trimmed;
    }

    private String trimOrNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private String normalizeJson(String json) {
        return (json == null || json.isBlank()) ? null : json.trim();
    }
}
