package com.kanban.client.api;

import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.enums.TaskPriority;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SearchAndExportApiClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void searchEncodesQueryAndPriorityFilters() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        PagedTaskResponse expected = new PagedTaskResponse(List.of(), 0, 50, 0, 0);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(expected));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        SearchAndExportApiClient client = new SearchAndExportApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        client.searchProjectTasks("jwt", 4L, "bug fix", TaskPriority.HIGH, 0, 50);

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        String url = captor.getValue().uri().toString();
        assertTrue(url.contains("/api/v1/projects/4/tasks/search?"));
        assertTrue(url.contains("query=bug+fix"));
        assertTrue(url.contains("priority=HIGH"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void exportCsvReturnsRawBytes() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<byte[]> response = mock(HttpResponse.class);

        byte[] payload = "Task Key,Title\nKAN-1,Demo\n".getBytes(StandardCharsets.UTF_8);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(payload);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        SearchAndExportApiClient client = new SearchAndExportApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        byte[] actual = client.exportCsv("jwt", 4L);

        assertEquals(payload.length, actual.length);
    }
}
