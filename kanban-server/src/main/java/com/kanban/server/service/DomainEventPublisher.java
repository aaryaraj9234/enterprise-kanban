package com.kanban.server.service;

import com.kanban.common.dto.DomainEventEnvelope;
import com.kanban.server.model.TaskEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Broadcasts real-time domain events to board and project STOMP topics.
 */
@Service
public class DomainEventPublisher {

    private final SimpMessagingTemplate messagingTemplate;

    public DomainEventPublisher(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public void publishTaskEvent(String eventType, TaskEntity task, String actorUsername, String summary) {
        DomainEventEnvelope envelope = new DomainEventEnvelope(
                eventType,
                task.getProject().getId(),
                task.getBoard().getId(),
                task.getId(),
                actorUsername,
                task.getVersion(),
                summary,
                Instant.now()
        );
        messagingTemplate.convertAndSend("/topic/boards/" + task.getBoard().getId(), envelope);
        messagingTemplate.convertAndSend("/topic/projects/" + task.getProject().getId(), envelope);
    }
}
