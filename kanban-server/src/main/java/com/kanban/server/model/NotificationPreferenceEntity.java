package com.kanban.server.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Per-user notification preferences mapped to {@code notification_preferences}.
 */
@Entity
@Table(name = "notification_preferences")
public class NotificationPreferenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private UserEntity user;

    @Column(name = "on_assign", nullable = false)
    private boolean onAssign = true;

    @Column(name = "on_comment", nullable = false)
    private boolean onComment = true;

    @Column(name = "on_mention", nullable = false)
    private boolean onMention = true;

    @Column(name = "on_deadline", nullable = false)
    private boolean onDeadline = true;

    @Column(name = "on_overdue", nullable = false)
    private boolean onOverdue = true;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public UserEntity getUser() {
        return user;
    }

    public void setUser(UserEntity user) {
        this.user = user;
    }

    public boolean isOnAssign() {
        return onAssign;
    }

    public void setOnAssign(boolean onAssign) {
        this.onAssign = onAssign;
    }

    public boolean isOnComment() {
        return onComment;
    }

    public void setOnComment(boolean onComment) {
        this.onComment = onComment;
    }

    public boolean isOnMention() {
        return onMention;
    }

    public void setOnMention(boolean onMention) {
        this.onMention = onMention;
    }

    public boolean isOnDeadline() {
        return onDeadline;
    }

    public void setOnDeadline(boolean onDeadline) {
        this.onDeadline = onDeadline;
    }

    public boolean isOnOverdue() {
        return onOverdue;
    }

    public void setOnOverdue(boolean onOverdue) {
        this.onOverdue = onOverdue;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
