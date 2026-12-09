package com.kanban.server.mapper;

import com.kanban.common.dto.AttachmentDto;
import com.kanban.common.dto.CommentDto;
import com.kanban.common.dto.NotificationDto;
import com.kanban.common.dto.NotificationPreferenceDto;
import com.kanban.server.model.AttachmentEntity;
import com.kanban.server.model.CommentEntity;
import com.kanban.server.model.NotificationEntity;
import com.kanban.server.model.NotificationPreferenceEntity;
import com.kanban.server.model.UserEntity;

/**
 * Maps comments, attachments, notifications, and notification preferences to shared DTOs.
 */
public final class CollaborationMapper {

    private CollaborationMapper() {
    }

    public static CommentDto toCommentDto(CommentEntity entity) {
        UserEntity author = entity.getAuthor();
        return new CommentDto(
                entity.getId(),
                entity.getTask().getId(),
                entity.getParentComment() != null ? entity.getParentComment().getId() : null,
                author.getId(),
                author.getUsername(),
                author.getFullName(),
                entity.isDeleted() ? "[deleted]" : entity.getBody(),
                entity.isEdited(),
                entity.isDeleted(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    public static AttachmentDto toAttachmentDto(AttachmentEntity entity) {
        UserEntity uploader = entity.getUploadedBy();
        return new AttachmentDto(
                entity.getId(),
                entity.getTask().getId(),
                uploader.getId(),
                uploader.getUsername(),
                entity.getOriginalFilename(),
                entity.getContentType(),
                entity.getSizeBytes(),
                entity.getSha256Hash(),
                entity.getCreatedAt()
        );
    }

    public static NotificationDto toNotificationDto(NotificationEntity entity) {
        return new NotificationDto(
                entity.getId(),
                entity.getRecipient().getId(),
                entity.getType(),
                entity.getTitle(),
                entity.getMessage(),
                entity.getEntityType(),
                entity.getEntityId(),
                entity.isRead(),
                entity.getCreatedAt()
        );
    }

    public static NotificationPreferenceDto toPreferenceDto(NotificationPreferenceEntity entity) {
        return new NotificationPreferenceDto(
                entity.getUser().getId(),
                entity.isOnAssign(),
                entity.isOnComment(),
                entity.isOnMention(),
                entity.isOnDeadline(),
                entity.isOnOverdue(),
                entity.getUpdatedAt()
        );
    }
}
