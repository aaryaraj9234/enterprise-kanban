package com.kanban.server.service;

import com.kanban.common.dto.CreateSavedFilterRequest;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.SavedFilterDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.TaskPriority;
import com.kanban.server.exception.ForbiddenException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.TaskMapper;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.SavedFilterEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.ChecklistItemRepository;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.SavedFilterRepository;
import com.kanban.server.repository.SubtaskRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dynamic server-side task filtering/pagination using JPA Specifications and user saved filters.
 */
@Service
public class TaskSearchService {

    private final TaskRepository taskRepository;
    private final SavedFilterRepository savedFilterRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final SubtaskRepository subtaskRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final DependencyEngine dependencyEngine;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ObjectMapper objectMapper;

    public TaskSearchService(
            TaskRepository taskRepository,
            SavedFilterRepository savedFilterRepository,
            ProjectRepository projectRepository,
            UserRepository userRepository,
            SubtaskRepository subtaskRepository,
            ChecklistItemRepository checklistItemRepository,
            DependencyEngine dependencyEngine,
            KanbanPermissionEvaluator permissionEvaluator,
            ObjectMapper objectMapper
    ) {
        this.taskRepository = taskRepository;
        this.savedFilterRepository = savedFilterRepository;
        this.projectRepository = projectRepository;
        this.userRepository = userRepository;
        this.subtaskRepository = subtaskRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.dependencyEngine = dependencyEngine;
        this.permissionEvaluator = permissionEvaluator;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public PagedTaskResponse searchProjectTasks(
            Long userId,
            Long projectId,
            String query,
            TaskPriority priority,
            Long statusId,
            Long assigneeId,
            Long labelId,
            LocalDate dueBefore,
            boolean includeArchived,
            int page,
            int size
    ) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);

        Specification<TaskEntity> spec = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("project").get("id"), projectId));
            if (!includeArchived) {
                predicates.add(cb.isFalse(root.get("archived")));
            }
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(root.get("taskKey")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("description"), "")), pattern)
                ));
            }
            if (priority != null) {
                predicates.add(cb.equal(root.get("priority"), priority));
            }
            if (statusId != null) {
                predicates.add(cb.equal(root.get("status").get("id"), statusId));
            }
            if (dueBefore != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("dueDate"), dueBefore));
            }
            if (assigneeId != null) {
                Join<Object, Object> assignees = root.join("assignees");
                predicates.add(cb.equal(assignees.get("id"), assigneeId));
                criteriaQuery.distinct(true);
            }
            if (labelId != null) {
                Join<Object, Object> labels = root.join("labels");
                predicates.add(cb.equal(labels.get("id"), labelId));
                criteriaQuery.distinct(true);
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        int boundedSize = Math.min(Math.max(size, 1), 100);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.ASC, "id"));
        Page<TaskEntity> result = taskRepository.findAll(spec, pageable);

        List<TaskDto> dtos = result.getContent().stream().map(this::toTaskDto).toList();
        return new PagedTaskResponse(
                dtos,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    @Transactional
    public SavedFilterDto createSavedFilter(Long userId, CreateSavedFilterRequest request) {
        try {
            objectMapper.readTree(request.filterCriteriaJson());
        } catch (Exception ex) {
            throw new IllegalArgumentException("filterCriteriaJson must be valid JSON");
        }
        ProjectEntity project = null;
        if (request.projectId() != null) {
            permissionEvaluator.requireProjectRole(userId, request.projectId(), Role.VIEWER);
            project = projectRepository.findById(request.projectId())
                    .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        }
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));

        SavedFilterEntity filter = new SavedFilterEntity();
        filter.setUser(user);
        filter.setProject(project);
        filter.setName(request.name().trim());
        filter.setFilterCriteriaJson(request.filterCriteriaJson().trim());
        return toSavedFilterDto(savedFilterRepository.save(filter));
    }

    @Transactional(readOnly = true)
    public List<SavedFilterDto> listMySavedFilters(Long userId) {
        return savedFilterRepository.findAllByUserIdOrderByNameAsc(userId)
                .stream()
                .map(this::toSavedFilterDto)
                .toList();
    }

    @Transactional
    public void deleteSavedFilter(Long userId, Long filterId) {
        SavedFilterEntity filter = savedFilterRepository.findById(filterId)
                .orElseThrow(() -> new ResourceNotFoundException("Saved filter not found"));
        if (!filter.getUser().getId().equals(userId)) {
            throw new ForbiddenException("Cannot delete another user's saved filter");
        }
        savedFilterRepository.delete(filter);
    }

    private TaskDto toTaskDto(TaskEntity entity) {
        int subtasks = subtaskRepository.countByTaskId(entity.getId());
        int completedSubtasks = subtaskRepository.countByTaskIdAndCompletedTrue(entity.getId());
        int items = checklistItemRepository.countTotalByTaskId(entity.getId());
        int completedItems = checklistItemRepository.countCompletedByTaskId(entity.getId());
        boolean blocked = dependencyEngine.isTaskCurrentlyBlocked(entity);
        return TaskMapper.toTaskDto(entity, subtasks, completedSubtasks, items, completedItems, blocked);
    }

    private SavedFilterDto toSavedFilterDto(SavedFilterEntity f) {
        return new SavedFilterDto(
                f.getId(),
                f.getUser().getId(),
                f.getProject() != null ? f.getProject().getId() : null,
                f.getName(),
                f.getFilterCriteriaJson(),
                f.getCreatedAt()
        );
    }
}
