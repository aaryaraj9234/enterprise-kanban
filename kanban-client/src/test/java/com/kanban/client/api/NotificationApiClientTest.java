package com.kanban.client.api;

import com.kanban.common.dto.NotificationDto;
import com.kanban.common.dto.NotificationPreferenceDto;
import com.kanban.common.dto.UpdateNotificationPreferenceRequest;
import com.kanban.common.enums.NotificationType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationApiClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void listsUnreadCountAndMarksRead() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> listResp = mock(HttpResponse.class);
        HttpResponse<String> countResp = mock(HttpResponse.class);
        HttpResponse<String> readResp = mock(HttpResponse.class);

        NotificationDto dto = new NotificationDto(
                5L, 1L, NotificationType.MENTIONED, "Mentioned", "@dev check task",
                null, 9L, false, Instant.now());

        when(listResp.statusCode()).thenReturn(200);
        when(listResp.body()).thenReturn(objectMapper.writeValueAsString(List.of(dto)));
        when(countResp.statusCode()).thenReturn(200);
        when(countResp.body()).thenReturn(objectMapper.writeValueAsString(Map.of("unreadCount", 3L)));
        when(readResp.statusCode()).thenReturn(200);
        when(readResp.body()).thenReturn(objectMapper.writeValueAsString(
                new NotificationDto(5L, 1L, NotificationType.MENTIONED, "Mentioned", "@dev check task",
                        null, 9L, true, Instant.now())));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(listResp, countResp, readResp);

        NotificationApiClient client = new NotificationApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        List<NotificationDto> items = client.listNotifications("jwt", true);
        long count = client.unreadCount("jwt");
        NotificationDto read = client.markRead("jwt", 5L);

        assertEquals(1, items.size());
        assertEquals(3L, count);
        assertTrue(read.read());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getsAndUpdatesNotificationPreferences() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> getResp = mock(HttpResponse.class);
        HttpResponse<String> putResp = mock(HttpResponse.class);

        NotificationPreferenceDto initial = new NotificationPreferenceDto(
                1L, true, true, true, true, true, Instant.now());
        NotificationPreferenceDto updated = new NotificationPreferenceDto(
                1L, true, false, true, true, false, Instant.now());

        when(getResp.statusCode()).thenReturn(200);
        when(getResp.body()).thenReturn(objectMapper.writeValueAsString(initial));
        when(putResp.statusCode()).thenReturn(200);
        when(putResp.body()).thenReturn(objectMapper.writeValueAsString(updated));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(getResp, putResp);

        NotificationApiClient client = new NotificationApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);

        NotificationPreferenceDto fetched = client.getPreferences("jwt");
        assertTrue(fetched.onComment());

        NotificationPreferenceDto saved = client.updatePreferences("jwt",
                new UpdateNotificationPreferenceRequest(true, false, true, true, false));
        assertFalse(saved.onComment());
        assertFalse(saved.onOverdue());

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, org.mockito.Mockito.times(2)).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("http://localhost:8080/api/v1/notifications/preferences",
                captor.getAllValues().get(1).uri().toString());
        assertEquals("PUT", captor.getAllValues().get(1).method());
    }
}
