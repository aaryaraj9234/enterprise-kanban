package com.kanban.server.service;

import com.kanban.common.dto.AutomationExecutionDto;
import com.kanban.common.dto.AutomationRuleDto;
import com.kanban.common.dto.CreateAutomationRuleRequest;
import com.kanban.common.enums.AutomationTriggerType;
import com.kanban.common.enums.NotificationType;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.model.AutomationExecutionEntity;
import com.kanban.server.model.AutomationRuleEntity;
import com.kanban.server.model.LabelEntity;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.AutomationExecutionRepository;
import com.kanban.server.repository.AutomationRuleRepository;
import com.kanban.server.repository.LabelRepository;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Event-driven automation rule engine with execution auditing, rule-visit cycle detection,
 * and bounded recursion depth ({@code maxDepth = 5}).
 */
@Service
public class AutomationEngine {

    public static final int MAX_EXECUTION_DEPTH = 5;

    private final AutomationRuleRepository ruleRepository;
    private final AutomationExecutionRepository executionRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final LabelRepository labelRepository;
    private final UserRepository userRepository;
    private final NotificationEngine notificationEngine;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ObjectMapper objectMapper;

    public AutomationEngine(
            AutomationRuleRepository ruleRepository,
            AutomationExecutionRepository executionRepository,
            ProjectRepository projectRepository,
            TaskRepository taskRepository,
            LabelRepository labelRepository,
            UserRepository userRepository,
            NotificationEngine notificationEngine,
            KanbanPermissionEvaluator permissionEvaluator,
            ObjectMapper objectMapper
    ) {
        this.ruleRepository = ruleRepository;
        this.executionRepository = executionRepository;
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.labelRepository = labelRepository;
        this.userRepository = userRepository;
        this.notificationEngine = notificationEngine;
        this.permissionEvaluator = permissionEvaluator;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AutomationRuleDto createRule(Long actorId, Long projectId, CreateAutomationRuleRequest request) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.PROJECT_MANAGER);
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        UserEntity actor = findUserOrThrow(actorId);

        validateJson(request.conditionsJson(), "conditionsJson");
        validateJson(request.actionsJson(), "actionsJson");
        if (request.triggerConfigJson() != null && !request.triggerConfigJson().isBlank()) {
            validateJson(request.triggerConfigJson(), "triggerConfigJson");
        }

        AutomationRuleEntity rule = new AutomationRuleEntity();
        rule.setProject(project);
        rule.setName(request.name().trim());
        rule.setTriggerType(request.triggerType());
        rule.setTriggerConfigJson(
                request.triggerConfigJson() == null || request.triggerConfigJson().isBlank()
                        ? null
                        : request.triggerConfigJson().trim()
        );
        rule.setConditionsJson(request.conditionsJson().trim());
        rule.setActionsJson(request.actionsJson().trim());
        rule.setEnabled(request.enabled());
        rule.setCreatedBy(actor);
        return toRuleDto(ruleRepository.save(rule));
    }

    @Transactional(readOnly = true)
    public List<AutomationRuleDto> listRules(Long userId, Long projectId) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        return ruleRepository.findAllByProjectIdOrderByNameAsc(projectId)
                .stream()
                .map(this::toRuleDto)
                .toList();
    }

    @Transactional
    public AutomationRuleDto setEnabled(Long actorId, Long ruleId, boolean enabled) {
        AutomationRuleEntity rule = findRuleWithAccess(actorId, ruleId, Role.PROJECT_MANAGER);
        rule.setEnabled(enabled);
        return toRuleDto(ruleRepository.saveAndFlush(rule));
    }

    @Transactional(readOnly = true)
    public List<AutomationExecutionDto> listExecutions(Long userId, Long ruleId) {
        findRuleWithAccess(userId, ruleId, Role.VIEWER);
        return executionRepository.findAllByRuleIdOrderByExecutedAtDescIdDesc(ruleId)
                .stream()
                .map(this::toExecutionDto)
                .toList();
    }

    @Transactional
    public void fireTrigger(AutomationTriggerType triggerType, TaskEntity task, UserEntity actor) {
        evaluateTrigger(triggerType, task, actor, 0, new HashSet<>());
    }

    private void evaluateTrigger(
            AutomationTriggerType triggerType,
            TaskEntity task,
            UserEntity actor,
            int depth,
            Set<Long> visitedRuleIds
    ) {
        List<AutomationRuleEntity> rules = ruleRepository
                .findAllByProjectIdAndTriggerTypeAndEnabledTrueOrderByIdAsc(task.getProject().getId(), triggerType);

        for (AutomationRuleEntity rule : rules) {
            if (depth >= MAX_EXECUTION_DEPTH || visitedRuleIds.contains(rule.getId())) {
                recordExecution(rule, task.getId(), AutomationExecutionEntity.Status.SKIPPED,
                        "Loop guard triggered (depth=" + depth + ", ruleId=" + rule.getId() + ")");
                continue;
            }
            try {
                if (!matchesConditions(rule.getConditionsJson(), task)) {
                    continue;
                }
                visitedRuleIds.add(rule.getId());
                boolean priorityChanged = executeActions(rule.getActionsJson(), task, actor);
                recordExecution(rule, task.getId(), AutomationExecutionEntity.Status.SUCCESS, null);
                if (priorityChanged) {
                    evaluateTrigger(AutomationTriggerType.PRIORITY_CHANGED, task, actor, depth + 1, visitedRuleIds);
                }
            } catch (Exception ex) {
                recordExecution(rule, task.getId(), AutomationExecutionEntity.Status.FAILED, ex.getMessage());
            }
        }
    }

    private boolean matchesConditions(String conditionsJson, TaskEntity task) {
        JsonNode node = parseJson(conditionsJson);
        if (node.hasNonNull("statusCode")) {
            if (!node.get("statusCode").asString().equalsIgnoreCase(task.getStatus().getCode())) {
                return false;
            }
        }
        if (node.hasNonNull("priority")) {
            if (!node.get("priority").asString().equalsIgnoreCase(task.getPriority().name())) {
                return false;
            }
        }
        if (node.hasNonNull("taskType")) {
            TaskType expected = TaskType.valueOf(node.get("taskType").asString().toUpperCase());
            if (task.getTaskType() != expected) {
                return false;
            }
        }
        return true;
    }

    private boolean executeActions(String actionsJson, TaskEntity task, UserEntity actor) {
        JsonNode root = parseJson(actionsJson);
        boolean priorityChanged = false;
        if (root.isArray()) {
            for (JsonNode action : root) {
                if (applySingleAction(action, task, actor)) {
                    priorityChanged = true;
                }
            }
        } else {
            priorityChanged = applySingleAction(root, task, actor);
        }
        taskRepository.saveAndFlush(task);
        return priorityChanged;
    }

    private boolean applySingleAction(JsonNode action, TaskEntity task, UserEntity actor) {
        boolean priorityChanged = false;
        if (action.hasNonNull("setPriority")) {
            TaskPriority next = TaskPriority.valueOf(action.get("setPriority").asString().toUpperCase());
            if (task.getPriority() != next) {
                task.setPriority(next);
                priorityChanged = true;
            }
        }
        if (action.hasNonNull("addLabelId")) {
            long labelId = action.get("addLabelId").asLong();
            LabelEntity label = labelRepository.findById(labelId)
                    .orElseThrow(() -> new ResourceNotFoundException("Label not found: " + labelId));
            if (label.getProject().getId().equals(task.getProject().getId())) {
                task.getLabels().add(label);
            }
        }
        if (action.hasNonNull("assignUserId")) {
            long userId = action.get("assignUserId").asLong();
            UserEntity user = findUserOrThrow(userId);
            task.getAssignees().add(user);
        }
        if (action.hasNonNull("notifyMessage")) {
            String msg = action.get("notifyMessage").asString();
            for (UserEntity recipient : task.getAssignees()) {
                notificationEngine.notifyUser(
                        recipient,
                        NotificationType.SYSTEM,
                        "Automation: " + task.getTaskKey(),
                        msg,
                        "TASK",
                        task.getId()
                );
            }
            if (task.getAssignees().isEmpty() && actor != null) {
                notificationEngine.notifyUser(
                        actor,
                        NotificationType.SYSTEM,
                        "Automation: " + task.getTaskKey(),
                        msg,
                        "TASK",
                        task.getId()
                );
            }
        }
        return priorityChanged;
    }

    private void recordExecution(
            AutomationRuleEntity rule,
            Long taskId,
            AutomationExecutionEntity.Status status,
            String errorMessage
    ) {
        AutomationExecutionEntity exec = new AutomationExecutionEntity();
        exec.setRule(rule);
        exec.setTaskId(taskId);
        exec.setStatus(status);
        exec.setErrorMessage(errorMessage);
        executionRepository.save(exec);
    }

    private JsonNode parseJson(String raw) {
        JsonNode node = objectMapper.readTree(raw);
        while (node != null && node.isString()) {
            node = objectMapper.readTree(node.asString());
        }
        return node;
    }

    private void validateJson(String raw, String field) {
        try {
            objectMapper.readTree(raw);
        } catch (Exception ex) {
            throw new IllegalArgumentException(field + " must be valid JSON");
        }
    }

    private AutomationRuleEntity findRuleWithAccess(Long userId, Long ruleId, Role requiredRole) {
        AutomationRuleEntity rule = ruleRepository.findById(ruleId)
                .orElseThrow(() -> new ResourceNotFoundException("Automation rule not found"));
        permissionEvaluator.requireProjectRole(userId, rule.getProject().getId(), requiredRole);
        return rule;
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }

    private AutomationRuleDto toRuleDto(AutomationRuleEntity r) {
        return new AutomationRuleDto(
                r.getId(),
                r.getProject().getId(),
                r.getName(),
                r.getTriggerType(),
                r.getTriggerConfigJson(),
                r.getConditionsJson(),
                r.getActionsJson(),
                r.isEnabled(),
                r.getCreatedBy().getId(),
                r.getVersion(),
                r.getCreatedAt(),
                r.getUpdatedAt()
        );
    }

    private AutomationExecutionDto toExecutionDto(AutomationExecutionEntity e) {
        return new AutomationExecutionDto(
                e.getId(),
                e.getRule().getId(),
                e.getRule().getName(),
                e.getTaskId(),
                e.getStatus().name(),
                e.getErrorMessage(),
                e.getExecutedAt()
        );
    }
}
