package com.kanban.server.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Allowed directed transition between two statuses within a workflow.
 */
@Entity
@Table(name = "workflow_transitions")
public class WorkflowTransitionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_id", nullable = false)
    private WorkflowEntity workflow;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_status_id", nullable = false)
    private WorkflowStatusEntity fromStatus;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_status_id", nullable = false)
    private WorkflowStatusEntity toStatus;

    @Column(name = "requires_approval", nullable = false)
    private boolean requiresApproval;

    @Column(name = "condition_expr", length = 500)
    private String conditionExpr;

    public Long getId() {
        return id;
    }

    public WorkflowEntity getWorkflow() {
        return workflow;
    }

    public void setWorkflow(WorkflowEntity workflow) {
        this.workflow = workflow;
    }

    public WorkflowStatusEntity getFromStatus() {
        return fromStatus;
    }

    public void setFromStatus(WorkflowStatusEntity fromStatus) {
        this.fromStatus = fromStatus;
    }

    public WorkflowStatusEntity getToStatus() {
        return toStatus;
    }

    public void setToStatus(WorkflowStatusEntity toStatus) {
        this.toStatus = toStatus;
    }

    public boolean isRequiresApproval() {
        return requiresApproval;
    }

    public void setRequiresApproval(boolean requiresApproval) {
        this.requiresApproval = requiresApproval;
    }

    public String getConditionExpr() {
        return conditionExpr;
    }

    public void setConditionExpr(String conditionExpr) {
        this.conditionExpr = conditionExpr;
    }
}
