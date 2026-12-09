package com.kanban.server.service;

import com.kanban.common.dto.CommentDto;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.UpdateCommentRequest;
import com.kanban.common.enums.NotificationType;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ForbiddenException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.CollaborationMapper;
import com.kanban.server.model.CommentEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.CommentRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Manages threaded task comments, @mention extraction, and comment/mention notifications.
 */
@Service
public class CommentService {

    private static final Pattern MENTION_PATTERN = Pattern.compile("(?<![a-zA-Z0-9._-])@([a-zA-Z0-9._-]{3,64})");

    private final CommentRepository commentRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final NotificationEngine notificationEngine;
    private final ActivityLogService activityLogService;

    public CommentService(
            CommentRepository commentRepository,
            TaskRepository taskRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator,
            NotificationEngine notificationEngine,
            ActivityLogService activityLogService
    ) {
        this.commentRepository = commentRepository;
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
        this.notificationEngine = notificationEngine;
        this.activityLogService = activityLogService;
    }

    @Transactional(readOnly = true)
    public List<CommentDto> listComments(Long userId, Long taskId) {
        TaskEntity task = findTaskWithAccess(userId, taskId, Role.VIEWER);
        return commentRepository.findAllByTaskIdOrderByCreatedAtAscIdAsc(task.getId())
                .stream()
                .map(CollaborationMapper::toCommentDto)
                .toList();
    }

    @Transactional
    public CommentDto addComment(Long actorId, Long taskId, CreateCommentRequest request) {
        TaskEntity task = findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        UserEntity actor = findUserOrThrow(actorId);

        CommentEntity parent = null;
        if (request.parentCommentId() != null) {
            parent = commentRepository.findWithTaskById(request.parentCommentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Parent comment not found"));
            if (!parent.getTask().getId().equals(taskId)) {
                throw new IllegalArgumentException("Parent comment does not belong to this task");
            }
        }

        CommentEntity comment = new CommentEntity();
        comment.setTask(task);
        comment.setParentComment(parent);
        comment.setAuthor(actor);
        comment.setBody(request.body().trim());
        CommentEntity saved = commentRepository.save(comment);

        activityLogService.record(
                task.getProject().getWorkspace().getOrganization().getId(),
                task.getProject().getId(),
                taskId,
                actor,
                "COMMENT_ADDED",
                "COMMENT",
                saved.getId(),
                Map.of("taskKey", task.getTaskKey())
        );

        dispatchMentionAndCommentNotifications(task, actor, saved.getBody());
        return CollaborationMapper.toCommentDto(saved);
    }

    @Transactional
    public CommentDto updateComment(Long actorId, Long commentId, UpdateCommentRequest request) {
        CommentEntity comment = commentRepository.findWithTaskById(commentId)
                .orElseThrow(() -> new ResourceNotFoundException("Comment not found"));
        Role role = permissionEvaluator.requireProjectRole(actorId, comment.getTask().getProject().getId(), Role.DEVELOPER);
        if (!comment.getAuthor().getId().equals(actorId) && !role.hasAtLeast(Role.PROJECT_MANAGER)) {
            throw new ForbiddenException("Only the comment author or a PROJECT_MANAGER can edit this comment");
        }
        if (comment.isDeleted()) {
            throw new IllegalArgumentException("Deleted comments cannot be edited");
        }
        if (request.version() != null && !request.version().equals(comment.getVersion())) {
            throw new ConflictException("Comment was modified concurrently. Refresh and retry.");
        }
        comment.setBody(request.body().trim());
        comment.setEdited(true);
        return CollaborationMapper.toCommentDto(commentRepository.saveAndFlush(comment));
    }

    @Transactional
    public CommentDto deleteComment(Long actorId, Long commentId) {
        CommentEntity comment = commentRepository.findWithTaskById(commentId)
                .orElseThrow(() -> new ResourceNotFoundException("Comment not found"));
        Role role = permissionEvaluator.requireProjectRole(actorId, comment.getTask().getProject().getId(), Role.DEVELOPER);
        if (!comment.getAuthor().getId().equals(actorId) && !role.hasAtLeast(Role.PROJECT_MANAGER)) {
            throw new ForbiddenException("Only the comment author or a PROJECT_MANAGER can delete this comment");
        }
        comment.setDeleted(true);
        comment.setBody("[deleted]");
        return CollaborationMapper.toCommentDto(commentRepository.saveAndFlush(comment));
    }

    private void dispatchMentionAndCommentNotifications(TaskEntity task, UserEntity actor, String body) {
        Set<Long> notifiedUserIds = new HashSet<>();
        notifiedUserIds.add(actor.getId());

        Matcher matcher = MENTION_PATTERN.matcher(body);
        while (matcher.find()) {
            String username = matcher.group(1);
            userRepository.findByUsernameIgnoreCase(username).ifPresent(mentioned -> {
                if (notifiedUserIds.add(mentioned.getId())
                        && permissionEvaluator.resolveProjectRole(mentioned.getId(), task.getProject()).isPresent()) {
                    notificationEngine.notifyUser(
                            mentioned,
                            NotificationType.MENTIONED,
                            "Mentioned on " + task.getTaskKey(),
                            actor.getUsername() + " mentioned you on " + task.getTaskKey() + ": " + task.getTitle(),
                            "TASK",
                            task.getId()
                    );
                }
            });
        }

        Set<UserEntity> followers = new HashSet<>(task.getAssignees());
        followers.addAll(task.getWatchers());
        for (UserEntity follower : followers) {
            if (notifiedUserIds.add(follower.getId())) {
                notificationEngine.notifyUser(
                        follower,
                        NotificationType.TASK_COMMENTED,
                        "New comment on " + task.getTaskKey(),
                        actor.getUsername() + " commented on " + task.getTaskKey(),
                        "TASK",
                        task.getId()
                );
            }
        }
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
