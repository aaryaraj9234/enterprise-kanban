package com.kanban.server.service;

import com.kanban.common.dto.DomainEventEnvelope;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent;

import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tracks live authenticated WebSocket viewers per project and broadcasts STOMP presence updates.
 */
@Component
public class ProjectPresenceTracker {

    private static final Pattern PROJECT_TOPIC = Pattern.compile("^/topic/projects/(\\d+)(?:/presence)?$");

    private final SimpMessagingTemplate messagingTemplate;
    private final Map<String, SubscriptionEntry> subscriptions = new ConcurrentHashMap<>();

    public ProjectPresenceTracker(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @EventListener
    public void onSubscribe(SessionSubscribeEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        String destination = accessor.getDestination();
        String sessionId = accessor.getSessionId();
        String subId = accessor.getSubscriptionId();
        Principal user = accessor.getUser();
        if (destination == null || sessionId == null || subId == null || user == null || user.getName() == null) {
            return;
        }
        Matcher matcher = PROJECT_TOPIC.matcher(destination);
        if (!matcher.matches()) {
            return;
        }
        Long projectId = Long.parseLong(matcher.group(1));
        subscriptions.put(key(sessionId, subId), new SubscriptionEntry(sessionId, projectId, user.getName()));
        publishPresence(projectId, user.getName());
    }

    @EventListener
    public void onUnsubscribe(SessionUnsubscribeEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        String sessionId = accessor.getSessionId();
        String subId = accessor.getSubscriptionId();
        if (sessionId == null || subId == null) {
            return;
        }
        SubscriptionEntry removed = subscriptions.remove(key(sessionId, subId));
        if (removed != null) {
            publishPresence(removed.projectId(), removed.username());
        }
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        String sessionId = event.getSessionId();
        if (sessionId == null) {
            return;
        }
        Set<Long> affectedProjects = ConcurrentHashMap.newKeySet();
        String lastUser = null;
        var it = subscriptions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, SubscriptionEntry> entry = it.next();
            if (entry.getValue().sessionId().equals(sessionId)) {
                affectedProjects.add(entry.getValue().projectId());
                lastUser = entry.getValue().username();
                it.remove();
            }
        }
        for (Long projectId : affectedProjects) {
            publishPresence(projectId, lastUser);
        }
    }

    public List<String> getActiveUsernames(Long projectId) {
        Set<String> usernames = new TreeSet<>();
        for (SubscriptionEntry entry : subscriptions.values()) {
            if (entry.projectId().equals(projectId)) {
                usernames.add(entry.username());
            }
        }
        return List.copyOf(usernames);
    }

    private void publishPresence(Long projectId, String actorUsername) {
        List<String> active = getActiveUsernames(projectId);
        DomainEventEnvelope envelope = new DomainEventEnvelope(
                "PRESENCE_UPDATE",
                projectId,
                null,
                null,
                actorUsername,
                null,
                String.join(", ", active),
                Instant.now()
        );
        messagingTemplate.convertAndSend("/topic/projects/" + projectId + "/presence", envelope);
    }

    private static String key(String sessionId, String subId) {
        return sessionId + ":" + subId;
    }

    private record SubscriptionEntry(String sessionId, Long projectId, String username) {
    }
}
