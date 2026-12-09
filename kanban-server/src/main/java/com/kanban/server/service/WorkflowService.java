package com.kanban.server.service;

import com.kanban.common.dto.CreateWorkflowRequest;
import com.kanban.common.dto.CreateWorkflowStatusRequest;
import com.kanban.common.dto.CreateWorkflowTransitionRequest;
import com.kanban.common.dto.WorkflowDto;
import com.kanban.common.dto.WorkflowStatusDto;
import com.kanban.common.dto.WorkflowTransitionDto;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.WorkflowStatusCategory;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.WorkflowMapper;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.model.WorkflowEntity;
import com.kanban.server.model.WorkflowStatusEntity;
import com.kanban.server.model.WorkflowTransitionEntity;
import com.kanban.server.repository.BoardColumnRepository;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.repository.WorkflowRepository;
import com.kanban.server.repository.WorkflowStatusRepository;
import com.kanban.server.repository.WorkflowTransitionRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages project workflows, custom statuses, transitions, and default Kanban workflow provisioning.
 */
@Service
public class WorkflowService {

    private final WorkflowRepository workflowRepository;
    private final WorkflowStatusRepository statusRepository;
    private final WorkflowTransitionRepository transitionRepository;
    private final BoardColumnRepository boardColumnRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ActivityLogService activityLogService;

    public WorkflowService(
            WorkflowRepository workflowRepository,
            WorkflowStatusRepository statusRepository,
            WorkflowTransitionRepository transitionRepository,
            BoardColumnRepository boardColumnRepository,
            ProjectRepository projectRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator,
            ActivityLogService activityLogService
    ) {
        this.workflowRepository = workflowRepository;
        this.statusRepository = statusRepository;
        this.transitionRepository = transitionRepository;
        this.boardColumnRepository = boardColumnRepository;
        this.projectRepository = projectRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public WorkflowDto createDefaultWorkflow(Long actorId, Long projectId) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.PROJECT_MANAGER);
        ProjectEntity project = findProjectOrThrow(projectId);
        WorkflowEntity created = provisionDefaultWorkflow(project);
        UserEntity actor = findUserOrThrow(actorId);
        activityLogService.record(
                project.getWorkspace().getOrganization().getId(), projectId, null, actor,
                "WORKFLOW_CREATED", "WORKFLOW", created.getId(),
                Map.of("name", created.getName(), "default", true)
        );
        return toDto(created);
    }

    @Transactional
    public WorkflowEntity getOrCreateDefaultWorkflow(ProjectEntity project) {
        List<WorkflowEntity> existing = workflowRepository.findAllByProjectIdOrderByNameAsc(project.getId());
        if (!existing.isEmpty()) {
            return existing.get(0);
        }
        return provisionDefaultWorkflow(project);
    }

    @Transactional
    public WorkflowDto createWorkflow(Long actorId, Long projectId, CreateWorkflowRequest request) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.PROJECT_MANAGER);
        ProjectEntity project = findProjectOrThrow(projectId);

        WorkflowEntity wf = new WorkflowEntity();
        wf.setProject(project);
        wf.setName(request.name().trim());
        wf.setTemplate(request.template());
        WorkflowEntity saved = workflowRepository.save(wf);

        activityLogService.record(
                project.getWorkspace().getOrganization().getId(), projectId, null, findUserOrThrow(actorId),
                "WORKFLOW_CREATED", "WORKFLOW", saved.getId(),
                Map.of("name", saved.getName())
        );
        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public List<WorkflowDto> listProjectWorkflows(Long userId, Long projectId) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        return workflowRepository.findAllByProjectIdOrderByNameAsc(projectId)
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public WorkflowDto getWorkflow(Long userId, Long workflowId) {
        WorkflowEntity wf = findWorkflowWithProjectAccess(userId, workflowId, Role.VIEWER);
        return toDto(wf);
    }

    @Transactional
    public WorkflowStatusDto addStatus(Long actorId, Long workflowId, CreateWorkflowStatusRequest request) {
        WorkflowEntity wf = findWorkflowWithProjectAccess(actorId, workflowId, Role.PROJECT_MANAGER);
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        if (statusRepository.existsByWorkflowIdAndCodeIgnoreCase(workflowId, code)) {
            throw new ConflictException("Status code already exists in this workflow");
        }

        WorkflowStatusEntity status = new WorkflowStatusEntity();
        status.setWorkflow(wf);
        status.setCode(code);
        status.setName(request.name().trim());
        status.setCategory(request.category());
        status.setColorHex(request.colorHex() == null || request.colorHex().isBlank() ? "#64748B" : request.colorHex());
        status.setSortOrder(request.sortOrder());
        status.setTerminal(request.terminal());
        return WorkflowMapper.toStatusDto(statusRepository.save(status));
    }

    @Transactional
    public void deleteStatus(Long actorId, Long workflowId, Long statusId) {
        findWorkflowWithProjectAccess(actorId, workflowId, Role.PROJECT_MANAGER);
        WorkflowStatusEntity status = findStatusInWorkflow(statusId, workflowId);
        if (boardColumnRepository.countByStatusId(statusId) > 0) {
            throw new ConflictException("Cannot delete workflow status that is mapped to an active board column");
        }
        statusRepository.delete(status);
    }

    @Transactional
    public WorkflowTransitionDto addTransition(
            Long actorId,
            Long workflowId,
            CreateWorkflowTransitionRequest request
    ) {
        WorkflowEntity wf = findWorkflowWithProjectAccess(actorId, workflowId, Role.PROJECT_MANAGER);
        if (request.fromStatusId().equals(request.toStatusId())) {
            throw new IllegalArgumentException("Source and target status must be different");
        }
        WorkflowStatusEntity from = findStatusInWorkflow(request.fromStatusId(), workflowId);
        WorkflowStatusEntity to = findStatusInWorkflow(request.toStatusId(), workflowId);

        if (transitionRepository.findByWorkflowIdAndFromStatusIdAndToStatusId(
                workflowId, from.getId(), to.getId()).isPresent()) {
            throw new ConflictException("Transition already exists between these statuses");
        }

        WorkflowTransitionEntity transition = new WorkflowTransitionEntity();
        transition.setWorkflow(wf);
        transition.setFromStatus(from);
        transition.setToStatus(to);
        transition.setRequiresApproval(request.requiresApproval());
        transition.setConditionExpr(
                request.conditionExpr() == null || request.conditionExpr().isBlank()
                        ? null
                        : request.conditionExpr().trim()
        );
        return WorkflowMapper.toTransitionDto(transitionRepository.save(transition));
    }

    @Transactional
    public void deleteTransition(Long actorId, Long workflowId, Long transitionId) {
        findWorkflowWithProjectAccess(actorId, workflowId, Role.PROJECT_MANAGER);
        WorkflowTransitionEntity transition = transitionRepository.findById(transitionId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow transition not found"));
        if (!transition.getWorkflow().getId().equals(workflowId)) {
            throw new ResourceNotFoundException("Transition does not belong to this workflow");
        }
        transitionRepository.delete(transition);
    }

    private WorkflowEntity provisionDefaultWorkflow(ProjectEntity project) {
        WorkflowEntity wf = new WorkflowEntity();
        wf.setProject(project);
        wf.setName("Default Software Workflow");
        wf.setTemplate(false);
        WorkflowEntity saved = workflowRepository.save(wf);

        WorkflowStatusEntity backlog = saveStatus(saved, "BACKLOG", "Backlog", WorkflowStatusCategory.TODO, "#64748B", 0, false);
        WorkflowStatusEntity todo = saveStatus(saved, "TO_DO", "To Do", WorkflowStatusCategory.TODO, "#3B82F6", 1, false);
        WorkflowStatusEntity inProgress = saveStatus(saved, "IN_PROGRESS", "In Progress", WorkflowStatusCategory.IN_PROGRESS, "#F59E0B", 2, false);
        WorkflowStatusEntity review = saveStatus(saved, "CODE_REVIEW", "Code Review", WorkflowStatusCategory.IN_PROGRESS, "#8B5CF6", 3, false);
        WorkflowStatusEntity testing = saveStatus(saved, "TESTING", "Testing", WorkflowStatusCategory.IN_PROGRESS, "#06B6D4", 4, false);
        WorkflowStatusEntity done = saveStatus(saved, "DONE", "Done", WorkflowStatusCategory.DONE, "#10B981", 5, true);

        saveTransition(saved, backlog, todo, false);
        saveTransition(saved, todo, backlog, false);
        saveTransition(saved, todo, inProgress, false);
        saveTransition(saved, inProgress, todo, false);
        saveTransition(saved, inProgress, review, false);
        saveTransition(saved, review, inProgress, false);
        saveTransition(saved, review, testing, false);
        saveTransition(saved, testing, inProgress, false);
        saveTransition(saved, testing, done, false);
        saveTransition(saved, done, testing, false);
        return saved;
    }

    private WorkflowStatusEntity saveStatus(
            WorkflowEntity wf,
            String code,
            String name,
            WorkflowStatusCategory category,
            String colorHex,
            int sortOrder,
            boolean terminal
    ) {
        WorkflowStatusEntity status = new WorkflowStatusEntity();
        status.setWorkflow(wf);
        status.setCode(code);
        status.setName(name);
        status.setCategory(category);
        status.setColorHex(colorHex);
        status.setSortOrder(sortOrder);
        status.setTerminal(terminal);
        return statusRepository.save(status);
    }

    private void saveTransition(
            WorkflowEntity wf,
            WorkflowStatusEntity from,
            WorkflowStatusEntity to,
            boolean requiresApproval
    ) {
        WorkflowTransitionEntity t = new WorkflowTransitionEntity();
        t.setWorkflow(wf);
        t.setFromStatus(from);
        t.setToStatus(to);
        t.setRequiresApproval(requiresApproval);
        transitionRepository.save(t);
    }

    private WorkflowDto toDto(WorkflowEntity wf) {
        return WorkflowMapper.toWorkflowDto(
                wf,
                statusRepository.findAllByWorkflowIdOrderBySortOrderAscIdAsc(wf.getId()),
                transitionRepository.findAllByWorkflowIdOrderByIdAsc(wf.getId())
        );
    }

    private WorkflowEntity findWorkflowWithProjectAccess(Long userId, Long workflowId, Role requiredRole) {
        WorkflowEntity wf = workflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow not found"));
        if (wf.getProject() != null) {
            permissionEvaluator.requireProjectRole(userId, wf.getProject().getId(), requiredRole);
        }
        return wf;
    }

    private WorkflowStatusEntity findStatusInWorkflow(Long statusId, Long workflowId) {
        WorkflowStatusEntity status = statusRepository.findById(statusId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow status not found"));
        if (!status.getWorkflow().getId().equals(workflowId)) {
            throw new IllegalArgumentException("Status does not belong to this workflow");
        }
        return status;
    }

    private ProjectEntity findProjectOrThrow(Long projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }
}
