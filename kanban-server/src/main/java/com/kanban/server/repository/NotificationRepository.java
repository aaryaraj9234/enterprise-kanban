package com.kanban.server.repository;

import com.kanban.common.enums.NotificationType;
import com.kanban.server.model.NotificationEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {

    Page<NotificationEntity> findAllByRecipientIdOrderByCreatedAtDescIdDesc(Long recipientId, Pageable pageable);

    Page<NotificationEntity> findAllByRecipientIdAndReadFalseOrderByCreatedAtDescIdDesc(Long recipientId, Pageable pageable);

    long countByRecipientIdAndReadFalse(Long recipientId);

    boolean existsByRecipientIdAndTypeAndEntityTypeAndEntityIdAndCreatedAtAfter(
            Long recipientId,
            NotificationType type,
            String entityType,
            Long entityId,
            Instant since
    );

    @Modifying
    @Query("UPDATE NotificationEntity n SET n.read = true WHERE n.recipient.id = :recipientId AND n.read = false")
    int markAllReadForRecipient(@Param("recipientId") Long recipientId);
}
