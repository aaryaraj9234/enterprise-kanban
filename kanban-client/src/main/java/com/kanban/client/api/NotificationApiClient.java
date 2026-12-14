package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.NotificationDto;
import com.kanban.common.dto.NotificationPreferenceDto;
import com.kanban.common.dto.UpdateNotificationPreferenceRequest;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * HTTP client for user notification inbox and read-status endpoints.
 */
public class NotificationApiClient {

    private final JsonHttpExecutor http;

    public NotificationApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public NotificationApiClient(
            String baseUrl,
            Duration requestTimeout,
            HttpClient httpClient,
            ObjectMapper objectMapper
    ) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public List<NotificationDto> listNotifications(String accessToken, boolean unreadOnly) {
        return http.send("GET", "/api/v1/notifications?unreadOnly=" + unreadOnly + "&page=0&size=50",
                null, accessToken, new TypeReference<>() {});
    }

    public long unreadCount(String accessToken) {
        Map<String, Long> res = http.send("GET", "/api/v1/notifications/unread-count",
                null, accessToken, new TypeReference<>() {});
        return res == null ? 0L : res.getOrDefault("unreadCount", 0L);
    }

    public NotificationDto markRead(String accessToken, Long notificationId) {
        return http.send("POST", "/api/v1/notifications/" + notificationId + "/read",
                null, accessToken, NotificationDto.class);
    }

    public void markAllRead(String accessToken) {
        http.send("POST", "/api/v1/notifications/read-all", null, accessToken, Void.class);
    }

    public NotificationPreferenceDto getPreferences(String accessToken) {
        return http.send("GET", "/api/v1/notifications/preferences", null, accessToken,
                NotificationPreferenceDto.class);
    }

    public NotificationPreferenceDto updatePreferences(
            String accessToken,
            UpdateNotificationPreferenceRequest request
    ) {
        return http.send("PUT", "/api/v1/notifications/preferences", request, accessToken,
                NotificationPreferenceDto.class);
    }
}
