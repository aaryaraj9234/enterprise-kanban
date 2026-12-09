package com.kanban.server.service;

import com.kanban.common.dto.ChecklistDto;
import com.kanban.common.dto.ChecklistItemDto;
import com.kanban.common.dto.CreateChecklistItemRequest;
import com.kanban.common.dto.CreateChecklistRequest;
import com.kanban.common.dto.CreateLabelRequest;
import com.kanban.common.dto.CreateSubtaskRequest;
import com.kanban.common.dto.LabelDto;
import com.kanban.common.dto.SubtaskDto;
import com.kanban.common.dto.UpdateSubtaskRequest;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.TaskMapper;
import com.kanban.server.model.ChecklistEntity;
import com.kanban.server.model.ChecklistItemEntity;
import com.kanban.server.model.LabelEntity;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.SubtaskEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.ChecklistItemRepository;
import com.kanban.server.repository.ChecklistRepository;
import com.kanban.server.repository.LabelRepository;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.SubtaskRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Manages project labels, task subtasks, and task checklists.
 */
@Service
public class TaskSubresourceService {

    private final LabelRepository labelRepository;
    private final SubtaskRepository subtaskRepository;
    private final ChecklistRepository checklistRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;

    public TaskSubresourceService(
            LabelRepository labelRepository,
            SubtaskRepository subtaskRepository,
            ChecklistRepository checklistRepository,
            ChecklistItemRepository checklistItemRepository,
            ProjectRepository projectRepository,
            TaskRepository taskRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator
    ) {
        this.labelRepository = labelRepository;
        this.subtaskRepository = subtaskRepository;
        this.checklistRepository = checklistRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
    }

    @Transactional(readOnly = true)
    public List<LabelDto> listLabels(Long userId, Long projectId) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        return labelRepository.findAllByProjectIdOrderByNameAsc(projectId)
                .stream()
                .map(TaskMapper::toLabelDto)
                .toList();
    }

    @Transactional
    public LabelDto createLabel(Long actorId, Long projectId, CreateLabelRequest request) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.TEAM_LEADER);
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        String name = request.name().trim();
        if (labelRepository.existsByProjectIdAndNameIgnoreCase(projectId, name)) {
            throw new ConflictException("Label already exists in this project");
        }
        LabelEntity label = new LabelEntity();
        label.setProject(project);
        label.setName(name);
        label.setColorHex(request.colorHex() == null || request.colorHex().isBlank() ? "#3B82F6" : request.colorHex());
        return TaskMapper.toLabelDto(labelRepository.save(label));
    }

    @Transactional
    public void deleteLabel(Long actorId, Long projectId, Long labelId) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.TEAM_LEADER);
        LabelEntity label = labelRepository.findById(labelId)
                .orElseThrow(() -> new ResourceNotFoundException("Label not found"));
        if (!label.getProject().getId().equals(projectId)) {
            throw new ResourceNotFoundException("Label does not belong to this project");
        }
        labelRepository.delete(label);
    }

    @Transactional(readOnly = true)
    public List<SubtaskDto> listSubtasks(Long userId, Long taskId) {
        findTaskWithAccess(userId, taskId, Role.VIEWER);
        return subtaskRepository.findAllByTaskIdOrderBySortOrderAscIdAsc(taskId)
                .stream()
                .map(TaskMapper::toSubtaskDto)
                .toList();
    }

    @Transactional
    public SubtaskDto createSubtask(Long actorId, Long taskId, CreateSubtaskRequest request) {
        TaskEntity task = findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        int sortOrder = subtaskRepository.countByTaskId(taskId);
        SubtaskEntity subtask = new SubtaskEntity();
        subtask.setTask(task);
        subtask.setTitle(request.title().trim());
        subtask.setAssignee(request.assigneeId() != null ? findUserOrThrow(request.assigneeId()) : null);
        subtask.setDueDate(request.dueDate());
        subtask.setSortOrder(sortOrder);
        return TaskMapper.toSubtaskDto(subtaskRepository.save(subtask));
    }

    @Transactional
    public SubtaskDto updateSubtask(Long actorId, Long taskId, Long subtaskId, UpdateSubtaskRequest request) {
        findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        SubtaskEntity subtask = subtaskRepository.findById(subtaskId)
                .orElseThrow(() -> new ResourceNotFoundException("Subtask not found"));
        if (!subtask.getTask().getId().equals(taskId)) {
            throw new ResourceNotFoundException("Subtask does not belong to this task");
        }
        if (request.version() != null && !request.version().equals(subtask.getVersion())) {
            throw new ConflictException("Subtask was modified concurrently. Refresh and retry.");
        }
        subtask.setTitle(request.title().trim());
        subtask.setAssignee(request.assigneeId() != null ? findUserOrThrow(request.assigneeId()) : null);
        subtask.setDueDate(request.dueDate());
        subtask.setCompleted(request.completed());
        return TaskMapper.toSubtaskDto(subtaskRepository.saveAndFlush(subtask));
    }

    @Transactional
    public void deleteSubtask(Long actorId, Long taskId, Long subtaskId) {
        findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        SubtaskEntity subtask = subtaskRepository.findById(subtaskId)
                .orElseThrow(() -> new ResourceNotFoundException("Subtask not found"));
        if (!subtask.getTask().getId().equals(taskId)) {
            throw new ResourceNotFoundException("Subtask does not belong to this task");
        }
        subtaskRepository.delete(subtask);
    }

    @Transactional(readOnly = true)
    public List<ChecklistDto> listChecklists(Long userId, Long taskId) {
        findTaskWithAccess(userId, taskId, Role.VIEWER);
        return checklistRepository.findAllByTaskIdOrderBySortOrderAscIdAsc(taskId)
                .stream()
                .map(c -> TaskMapper.toChecklistDto(c, checklistItemRepository.findAllByChecklistIdOrderBySortOrderAscIdAsc(c.getId())))
                .toList();
    }

    @Transactional
    public ChecklistDto createChecklist(Long actorId, Long taskId, CreateChecklistRequest request) {
        TaskEntity task = findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        List<ChecklistEntity> existing = checklistRepository.findAllByTaskIdOrderBySortOrderAscIdAsc(taskId);
        ChecklistEntity checklist = new ChecklistEntity();
        checklist.setTask(task);
        checklist.setTitle(request.title().trim());
        checklist.setSortOrder(existing.size());
        return TaskMapper.toChecklistDto(checklistRepository.save(checklist), List.of());
    }

    @Transactional
    public ChecklistItemDto addChecklistItem(
            Long actorId,
            Long taskId,
            Long checklistId,
            CreateChecklistItemRequest request
    ) {
        findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        ChecklistEntity checklist = findChecklistInTask(checklistId, taskId);
        List<ChecklistItemEntity> existing = checklistItemRepository.findAllByChecklistIdOrderBySortOrderAscIdAsc(checklistId);
        ChecklistItemEntity item = new ChecklistItemEntity();
        item.setChecklist(checklist);
        item.setContent(request.content().trim());
        item.setSortOrder(existing.size());
        return TaskMapper.toChecklistItemDto(checklistItemRepository.save(item));
    }

    @Transactional
    public ChecklistItemDto setChecklistItemCompleted(
            Long actorId,
            Long taskId,
            Long checklistId,
            Long itemId,
            boolean completed
    ) {
        findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        findChecklistInTask(checklistId, taskId);
        ChecklistItemEntity item = checklistItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Checklist item not found"));
        if (!item.getChecklist().getId().equals(checklistId)) {
            throw new ResourceNotFoundException("Checklist item does not belong to this checklist");
        }
        item.setCompleted(completed);
        return TaskMapper.toChecklistItemDto(checklistItemRepository.save(item));
    }

    private ChecklistEntity findChecklistInTask(Long checklistId, Long taskId) {
        ChecklistEntity checklist = checklistRepository.findById(checklistId)
                .orElseThrow(() -> new ResourceNotFoundException("Checklist not found"));
        if (!checklist.getTask().getId().equals(taskId)) {
            throw new ResourceNotFoundException("Checklist does not belong to this task");
        }
        return checklist;
    }

    private TaskEntity findTaskWithAccess(Long userId, Long taskId, Role requiredRole) {
        TaskEntity task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        permissionEvaluator.requireProjectRole(userId, task.getProject().getId(), requiredRole);
        return task;
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }
}
