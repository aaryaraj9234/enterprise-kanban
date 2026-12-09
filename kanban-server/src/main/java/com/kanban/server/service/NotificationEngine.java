package com.kanban.server.service;

import com.kanban.common.dto.NotificationDto;
import com.kanban.common.dto.NotificationPreferenceDto;
import com.kanban.common.dto.UpdateNotificationPreferenceRequest;
import com.kanban.common.enums.NotificationType;
import com.kanban.server.exception.ForbiddenException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.CollaborationMapper;
import com.kanban.server.model.NotificationEntity;
import com.kanban.server.model.NotificationPreferenceEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.NotificationPreferenceRepository;
import com.kanban.server.repository.NotificationRepository;
import com.kanban.server.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Evaluates user notification preferences, persists in-app alerts, and manages inbox read state.
 */
@Service
public class NotificationEngine {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;

    public NotificationEngine(
            NotificationRepository notificationRepository,
            NotificationPreferenceRepository preferenceRepository,
            UserRepository userRepository
    ) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public void notifyUser(
            UserEntity recipient,
            NotificationType type,
            String title,
            String message,
            String entityType,
            Long entityId
    ) {
        if (recipient == null || !isEnabledForUser(recipient.getId(), type)) {
            return;
        }
        NotificationEntity notification = new NotificationEntity();
        notification.setRecipient(recipient);
        notification.setType(type);
        notification.setTitle(truncate(title, 180));
        notification.setMessage(truncate(message, 1000));
        notification.setEntityType(entityType);
        notification.setEntityId(entityId);
        notificationRepository.save(notification);
    }

    @Transactional(readOnly = true)
    public List<NotificationDto> listNotifications(Long userId, boolean unreadOnly, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<NotificationEntity> result = unreadOnly
                ? notificationRepository.findAllByRecipientIdAndReadFalseOrderByCreatedAtDescIdDesc(userId, pageable)
                : notificationRepository.findAllByRecipientIdOrderByCreatedAtDescIdDesc(userId, pageable);
        return result.stream().map(CollaborationMapper::toNotificationDto).toList();
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notificationRepository.countByRecipientIdAndReadFalse(userId);
    }

    @Transactional
    public NotificationDto markRead(Long userId, Long notificationId) {
        NotificationEntity notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (!notification.getRecipient().getId().equals(userId)) {
            throw new ForbiddenException("Cannot access another user's notification");
        }
        notification.setRead(true);
        return CollaborationMapper.toNotificationDto(notificationRepository.save(notification));
    }

    @Transactional
    public int markAllRead(Long userId) {
        return notificationRepository.markAllReadForRecipient(userId);
    }

    @Transactional
    public NotificationPreferenceDto getPreferences(Long userId) {
        return CollaborationMapper.toPreferenceDto(getOrCreatePreferences(userId));
    }

    @Transactional
    public NotificationPreferenceDto updatePreferences(Long userId, UpdateNotificationPreferenceRequest request) {
        NotificationPreferenceEntity prefs = getOrCreatePreferences(userId);
        prefs.setOnAssign(request.onAssign());
        prefs.setOnComment(request.onComment());
        prefs.setOnMention(request.onMention());
        prefs.setOnDeadline(request.onDeadline());
        prefs.setOnOverdue(request.onOverdue());
        return CollaborationMapper.toPreferenceDto(preferenceRepository.saveAndFlush(prefs));
    }

    private NotificationPreferenceEntity getOrCreatePreferences(Long userId) {
        return preferenceRepository.findByUserId(userId)
                .orElseGet(() -> {
                    UserEntity user = userRepository.findById(userId)
                            .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
                    NotificationPreferenceEntity created = new NotificationPreferenceEntity();
                    created.setUser(user);
                    return preferenceRepository.save(created);
                });
    }

    private boolean isEnabledForUser(Long userId, NotificationType type) {
        return preferenceRepository.findByUserId(userId)
                .map(prefs -> switch (type) {
                    case TASK_ASSIGNED -> prefs.isOnAssign();
                    case TASK_COMMENTED -> prefs.isOnComment();
                    case MENTIONED -> prefs.isOnMention();
                    case DEADLINE_APPROACHING -> prefs.isOnDeadline();
                    case TASK_OVERDUE -> prefs.isOnOverdue();
                    case SYSTEM -> true;
                })
                .orElse(true);
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
