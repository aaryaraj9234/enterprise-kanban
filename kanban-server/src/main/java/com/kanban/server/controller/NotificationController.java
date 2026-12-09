package com.kanban.server.controller;

import com.kanban.common.dto.NotificationDto;
import com.kanban.common.dto.NotificationPreferenceDto;
import com.kanban.common.dto.UpdateNotificationPreferenceRequest;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.NotificationEngine;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * REST endpoints for user notification inbox, read actions, and delivery preferences.
 */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationEngine notificationEngine;

    public NotificationController(NotificationEngine notificationEngine) {
        this.notificationEngine = notificationEngine;
    }

    @GetMapping
    public ResponseEntity<List<NotificationDto>> listNotifications(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return ResponseEntity.ok(notificationEngine.listNotifications(
                PrincipalUtil.requireUserId(principal), unreadOnly, page, size));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<Map<String, Long>> unreadCount(
            @AuthenticationPrincipal KanbanUserPrincipal principal
    ) {
        long count = notificationEngine.unreadCount(PrincipalUtil.requireUserId(principal));
        return ResponseEntity.ok(Map.of("unreadCount", count));
    }

    @PostMapping("/{notificationId}/read")
    public ResponseEntity<NotificationDto> markRead(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long notificationId
    ) {
        return ResponseEntity.ok(notificationEngine.markRead(
                PrincipalUtil.requireUserId(principal), notificationId));
    }

    @PostMapping("/read-all")
    public ResponseEntity<Map<String, Integer>> markAllRead(
            @AuthenticationPrincipal KanbanUserPrincipal principal
    ) {
        int updated = notificationEngine.markAllRead(PrincipalUtil.requireUserId(principal));
        return ResponseEntity.ok(Map.of("markedRead", updated));
    }

    @GetMapping("/preferences")
    public ResponseEntity<NotificationPreferenceDto> getPreferences(
            @AuthenticationPrincipal KanbanUserPrincipal principal
    ) {
        return ResponseEntity.ok(notificationEngine.getPreferences(PrincipalUtil.requireUserId(principal)));
    }

    @PutMapping("/preferences")
    public ResponseEntity<NotificationPreferenceDto> updatePreferences(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @Valid @RequestBody UpdateNotificationPreferenceRequest request
    ) {
        return ResponseEntity.ok(notificationEngine.updatePreferences(
                PrincipalUtil.requireUserId(principal), request));
    }
}
