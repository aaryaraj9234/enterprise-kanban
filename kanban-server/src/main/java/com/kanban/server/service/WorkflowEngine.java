package com.kanban.server.service;

import com.kanban.common.enums.Role;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ForbiddenException;
import com.kanban.server.model.BoardColumnEntity;
import com.kanban.server.model.WorkflowTransitionEntity;
import com.kanban.server.repository.WorkflowTransitionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Domain engine validating workflow transitions, approval gates, transition conditions, and column WIP limits.
 */
@Service
public class WorkflowEngine {

    private final WorkflowTransitionRepository transitionRepository;

    public WorkflowEngine(WorkflowTransitionRepository transitionRepository) {
        this.transitionRepository = transitionRepository;
    }

    @Transactional(readOnly = true)
    public void validateMove(
            Long workflowId,
            Long fromStatusId,
            BoardColumnEntity targetColumn,
            Role actorRole,
            long currentTargetColumnTaskCount,
            Map<String, Boolean> conditionContext
    ) {
        Long toStatusId = targetColumn.getStatus().getId();
        if (!fromStatusId.equals(toStatusId)) {
            WorkflowTransitionEntity transition = transitionRepository
                    .findByWorkflowIdAndFromStatusIdAndToStatusId(workflowId, fromStatusId, toStatusId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Transition to status '" + targetColumn.getStatus().getCode() + "' is not allowed"));

            if (transition.isRequiresApproval() && (actorRole == null || !actorRole.hasAtLeast(Role.TEAM_LEADER))) {
                throw new ForbiddenException(
                        "Transition to '" + targetColumn.getStatus().getCode()
                                + "' requires TEAM_LEADER or higher approval");
            }

            evaluateCondition(transition.getConditionExpr(), conditionContext);
        }

        Integer wipLimit = targetColumn.getWipLimit();
        if (!fromStatusId.equals(toStatusId) && wipLimit != null && currentTargetColumnTaskCount >= wipLimit) {
            throw new ConflictException(
                    "Column '" + targetColumn.getName() + "' has reached its WIP limit of " + wipLimit);
        }
    }

    private void evaluateCondition(String conditionExpr, Map<String, Boolean> conditionContext) {
        if (conditionExpr == null || conditionExpr.isBlank()) {
            return;
        }
        String[] tokens = conditionExpr.split(",");
        for (String raw : tokens) {
            String token = raw.trim();
            if (token.isEmpty()) {
                continue;
            }
            boolean satisfied = conditionContext != null && Boolean.TRUE.equals(conditionContext.get(token));
            if (!satisfied) {
                throw new IllegalArgumentException("Transition condition not satisfied: " + token);
            }
        }
    }
}
