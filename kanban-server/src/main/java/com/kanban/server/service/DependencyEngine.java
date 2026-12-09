package com.kanban.server.service;

import com.kanban.common.dto.CreateDependencyRequest;
import com.kanban.common.dto.DependencyOverrideRequest;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.common.enums.DependencyType;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.WorkflowStatusCategory;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.TaskMapper;
import com.kanban.server.model.TaskDependencyEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.model.WorkflowStatusEntity;
import com.kanban.server.repository.TaskDependencyRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Enforces DAG cycle-free task dependencies, blocking rules across all four dependency types,
 * and manager-approved dependency overrides.
 */
@Service
public class DependencyEngine {

    private final TaskDependencyRepository dependencyRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ActivityLogService activityLogService;

    public DependencyEngine(
            TaskDependencyRepository dependencyRepository,
            TaskRepository taskRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator,
            ActivityLogService activityLogService
    ) {
        this.dependencyRepository = dependencyRepository;
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public TaskDependencyDto createDependency(Long actorId, CreateDependencyRequest request) {
        if (request.predecessorTaskId().equals(request.successorTaskId())) {
            throw new IllegalArgumentException("A task cannot depend on itself");
        }
        TaskEntity predecessor = taskRepository.findById(request.predecessorTaskId())
                .orElseThrow(() -> new ResourceNotFoundException("Predecessor task not found"));
        TaskEntity successor = taskRepository.findById(request.successorTaskId())
                .orElseThrow(() -> new ResourceNotFoundException("Successor task not found"));

        Long projectId = predecessor.getProject().getId();
        if (!projectId.equals(successor.getProject().getId())) {
            throw new IllegalArgumentException("Dependencies must link tasks within the same project");
        }
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.DEVELOPER);

        if (dependencyRepository.existsByPredecessorTaskIdAndSuccessorTaskIdAndDependencyType(
                predecessor.getId(), successor.getId(), request.dependencyType())) {
            throw new ConflictException("This dependency already exists");
        }

        if (introducesCycle(projectId, predecessor.getId(), successor.getId())) {
            throw new ConflictException("Adding this dependency introduces a cycle in the task dependency graph");
        }

        UserEntity actor = findUserOrThrow(actorId);
        TaskDependencyEntity entity = new TaskDependencyEntity();
        entity.setPredecessorTask(predecessor);
        entity.setSuccessorTask(successor);
        entity.setDependencyType(request.dependencyType());
        TaskDependencyEntity saved = dependencyRepository.save(entity);

        activityLogService.record(
                predecessor.getProject().getWorkspace().getOrganization().getId(),
                projectId,
                successor.getId(),
                actor,
                "DEPENDENCY_CREATED",
                "TASK_DEPENDENCY",
                saved.getId(),
                Map.of(
                        "predecessor", predecessor.getTaskKey(),
                        "successor", successor.getTaskKey(),
                        "type", request.dependencyType().name()
                )
        );
        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public List<TaskDependencyDto> listForTask(Long userId, Long taskId) {
        TaskEntity task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        permissionEvaluator.requireProjectRole(userId, task.getProject().getId(), Role.VIEWER);

        Set<TaskDependencyEntity> combined = new LinkedHashSet<>();
        combined.addAll(dependencyRepository.findAllBySuccessorTaskId(taskId));
        combined.addAll(dependencyRepository.findAllByPredecessorTaskId(taskId));
        return combined.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<TaskDependencyDto> listForProject(Long userId, Long projectId) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        return dependencyRepository.findAllByProjectId(projectId).stream().map(this::toDto).toList();
    }

    @Transactional
    public TaskDependencyDto recordOverride(Long actorId, Long dependencyId, DependencyOverrideRequest request) {
        TaskDependencyEntity dep = dependencyRepository.findWithTasksById(dependencyId)
                .orElseThrow(() -> new ResourceNotFoundException("Task dependency not found"));
        Long projectId = dep.getSuccessorTask().getProject().getId();
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.PROJECT_MANAGER);

        UserEntity actor = findUserOrThrow(actorId);
        dep.setOverrideApprovedBy(actor);
        dep.setOverrideReason(request.reason().trim());
        TaskDependencyEntity saved = dependencyRepository.saveAndFlush(dep);

        activityLogService.record(
                dep.getSuccessorTask().getProject().getWorkspace().getOrganization().getId(),
                projectId,
                dep.getSuccessorTask().getId(),
                actor,
                "DEPENDENCY_OVERRIDDEN",
                "TASK_DEPENDENCY",
                saved.getId(),
                Map.of("reason", saved.getOverrideReason())
        );
        return toDto(saved);
    }

    @Transactional
    public void deleteDependency(Long actorId, Long dependencyId) {
        TaskDependencyEntity dep = dependencyRepository.findWithTasksById(dependencyId)
                .orElseThrow(() -> new ResourceNotFoundException("Task dependency not found"));
        permissionEvaluator.requireProjectRole(actorId, dep.getSuccessorTask().getProject().getId(), Role.DEVELOPER);
        dependencyRepository.delete(dep);
    }

    @Transactional(readOnly = true)
    public void validateTaskTransition(TaskEntity task, WorkflowStatusEntity targetStatus) {
        List<TaskDependencyEntity> incoming = dependencyRepository.findAllBySuccessorTaskId(task.getId());
        for (TaskDependencyEntity dep : incoming) {
            if (dep.getOverrideApprovedBy() != null) {
                continue;
            }
            if (isBlockingTargetStatus(dep, targetStatus)) {
                throw new ConflictException(
                        "Task " + task.getTaskKey() + " is blocked by "
                                + dep.getPredecessorTask().getTaskKey()
                                + " (" + dep.getDependencyType().name() + ")"
                );
            }
        }
    }

    @Transactional(readOnly = true)
    public boolean isTaskCurrentlyBlocked(TaskEntity task) {
        if (isFinished(task.getStatus())) {
            return false;
        }
        return dependencyRepository.findAllBySuccessorTaskId(task.getId())
                .stream()
                .anyMatch(this::isCurrentlyUnsatisfied);
    }

    private boolean introducesCycle(Long projectId, Long predecessorId, Long successorId) {
        List<TaskDependencyEntity> edges = dependencyRepository.findAllByProjectId(projectId);
        Map<Long, List<Long>> adjacency = new HashMap<>();
        for (TaskDependencyEntity edge : edges) {
            adjacency.computeIfAbsent(edge.getPredecessorTask().getId(), k -> new ArrayList<>())
                    .add(edge.getSuccessorTask().getId());
        }

        // Iterative DFS from successorId; if predecessorId is reachable, adding predecessorId -> successorId forms a cycle
        Deque<Long> stack = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        stack.push(successorId);
        while (!stack.isEmpty()) {
            Long current = stack.pop();
            if (current.equals(predecessorId)) {
                return true;
            }
            if (visited.add(current)) {
                for (Long next : adjacency.getOrDefault(current, List.of())) {
                    if (!visited.contains(next)) {
                        stack.push(next);
                    }
                }
            }
        }
        return false;
    }

    private boolean isBlockingTargetStatus(TaskDependencyEntity dep, WorkflowStatusEntity targetStatus) {
        WorkflowStatusEntity predStatus = dep.getPredecessorTask().getStatus();
        DependencyType type = dep.getDependencyType();

        boolean targetFinishing = isFinished(targetStatus);
        boolean targetStarting = targetStatus.getCategory() == WorkflowStatusCategory.IN_PROGRESS;

        return switch (type) {
            case FINISH_TO_START -> (targetStarting || targetFinishing) && !isFinished(predStatus);
            case START_TO_START -> (targetStarting || targetFinishing) && !hasStarted(predStatus);
            case FINISH_TO_FINISH -> targetFinishing && !isFinished(predStatus);
            case START_TO_FINISH -> targetFinishing && !hasStarted(predStatus);
        };
    }

    private boolean isCurrentlyUnsatisfied(TaskDependencyEntity dep) {
        if (dep.getOverrideApprovedBy() != null) {
            return false;
        }
        WorkflowStatusEntity predStatus = dep.getPredecessorTask().getStatus();
        return switch (dep.getDependencyType()) {
            case FINISH_TO_START, FINISH_TO_FINISH -> !isFinished(predStatus);
            case START_TO_START, START_TO_FINISH -> !hasStarted(predStatus);
        };
    }

    private boolean isFinished(WorkflowStatusEntity status) {
        return status.isTerminal() || status.getCategory() == WorkflowStatusCategory.DONE;
    }

    private boolean hasStarted(WorkflowStatusEntity status) {
        return status.getCategory() != WorkflowStatusCategory.TODO || isFinished(status);
    }

    private TaskDependencyDto toDto(TaskDependencyEntity dep) {
        return TaskMapper.toDependencyDto(dep, isCurrentlyUnsatisfied(dep));
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }
}
