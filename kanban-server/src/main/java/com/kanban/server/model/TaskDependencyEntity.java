package com.kanban.server.model;

import com.kanban.common.enums.DependencyType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Directed dependency edge between a predecessor and successor {@link TaskEntity}.
 */
@Entity
@Table(name = "task_dependencies")
public class TaskDependencyEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "predecessor_task_id", nullable = false)
    private TaskEntity predecessorTask;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "successor_task_id", nullable = false)
    private TaskEntity successorTask;

    @Enumerated(EnumType.STRING)
    @Column(name = "dependency_type", nullable = false, length = 24)
    private DependencyType dependencyType = DependencyType.FINISH_TO_START;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "override_approved_by")
    private UserEntity overrideApprovedBy;

    @Column(name = "override_reason", length = 500)
    private String overrideReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public TaskEntity getPredecessorTask() {
        return predecessorTask;
    }

    public void setPredecessorTask(TaskEntity predecessorTask) {
        this.predecessorTask = predecessorTask;
    }

    public TaskEntity getSuccessorTask() {
        return successorTask;
    }

    public void setSuccessorTask(TaskEntity successorTask) {
        this.successorTask = successorTask;
    }

    public DependencyType getDependencyType() {
        return dependencyType;
    }

    public void setDependencyType(DependencyType dependencyType) {
        this.dependencyType = dependencyType;
    }

    public UserEntity getOverrideApprovedBy() {
        return overrideApprovedBy;
    }

    public void setOverrideApprovedBy(UserEntity overrideApprovedBy) {
        this.overrideApprovedBy = overrideApprovedBy;
    }

    public String getOverrideReason() {
        return overrideReason;
    }

    public void setOverrideReason(String overrideReason) {
        this.overrideReason = overrideReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
