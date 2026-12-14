package com.kanban.client.api;

import com.kanban.common.dto.CreateSavedFilterRequest;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.SavedFilterDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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

    @Test
    @SuppressWarnings("unchecked")
    void createsAndListsSavedFilters() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> createResp = mock(HttpResponse.class);
        HttpResponse<String> listResp = mock(HttpResponse.class);

        SavedFilterDto filter = new SavedFilterDto(7L, 1L, 4L, "High Bug", "{\"query\":\"bug\"}", java.time.Instant.now());
        when(createResp.statusCode()).thenReturn(201);
        when(createResp.body()).thenReturn(objectMapper.writeValueAsString(filter));
        when(listResp.statusCode()).thenReturn(200);
        when(listResp.body()).thenReturn(objectMapper.writeValueAsString(List.of(filter)));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(createResp, listResp);

        SearchAndExportApiClient client = new SearchAndExportApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        SavedFilterDto created = client.createSavedFilter("jwt", new CreateSavedFilterRequest(4L, "High Bug", "{\"query\":\"bug\"}"));
        List<SavedFilterDto> filters = client.listSavedFilters("jwt");

        assertEquals(7L, created.id());
        assertEquals(1, filters.size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void encodesDueBeforeSearchAndImportsCsvTasks() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> searchResp = mock(HttpResponse.class);
        HttpResponse<String> importResp = mock(HttpResponse.class);
        HttpResponse<byte[]> jsonResp = mock(HttpResponse.class);

        PagedTaskResponse emptySearch = new PagedTaskResponse(List.of(), 0, 50, 0, 0);
        TaskDto imported = new TaskDto(
                15L, "KAN-15", 4L, 2L, 8L, 1L, "TO_DO", "To Do", null,
                "Imported Row", null, TaskType.STANDARD, TaskPriority.HIGH,
                null, LocalDate.of(2026, 12, 20), null, BigDecimal.ZERO, 0, null, null,
                false, 1L, 1L, 0L, Instant.now(), Instant.now(),
                List.of(), List.of(), List.of(), 0, 0, 0, 0, 0, false
        );

        when(searchResp.statusCode()).thenReturn(200);
        when(searchResp.body()).thenReturn(objectMapper.writeValueAsString(emptySearch));
        when(importResp.statusCode()).thenReturn(201);
        when(importResp.body()).thenReturn(objectMapper.writeValueAsString(List.of(imported)));
        when(jsonResp.statusCode()).thenReturn(200);
        when(jsonResp.body()).thenReturn("{\"project\":{}}".getBytes(StandardCharsets.UTF_8));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(searchResp, importResp, jsonResp);

        SearchAndExportApiClient client = new SearchAndExportApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        client.searchProjectTasks("jwt", 4L, null, TaskPriority.CRITICAL,
                LocalDate.of(2026, 12, 25), true, 0, 50);
        List<TaskDto> result = client.importCsv("jwt", 4L, 2L, "tasks.csv",
                "Title,Priority\nImported Row,HIGH\n".getBytes(StandardCharsets.UTF_8));
        byte[] backupBytes = client.exportJson("jwt", 4L);

        assertEquals(1, result.size());
        assertEquals("KAN-15", result.get(0).taskKey());
        assertEquals("{\"project\":{}}", new String(backupBytes, StandardCharsets.UTF_8));

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, org.mockito.Mockito.times(3)).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        String searchUrl = captor.getAllValues().get(0).uri().toString();
        assertTrue(searchUrl.contains("dueBefore=2026-12-25"));
        assertTrue(searchUrl.contains("includeArchived=true"));
        assertTrue(captor.getAllValues().get(1).uri().toString().endsWith("/api/v1/projects/4/boards/2/import/csv"));
        assertTrue(captor.getAllValues().get(2).uri().toString().endsWith("/api/v1/projects/4/export/json"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void importsProjectJsonBackupWithOverrideKey() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> importResp = mock(HttpResponse.class);
        ProjectDto restored = new ProjectDto(
                9L, 3L, "RST", "Restored", null, null, 1L, "pm",
                null, null, BigDecimal.ZERO, false, false, 0L, Instant.now(), Instant.now()
        );

        when(importResp.statusCode()).thenReturn(201);
        when(importResp.body()).thenReturn(objectMapper.writeValueAsString(restored));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(importResp);

        SearchAndExportApiClient client = new SearchAndExportApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        ProjectDto actual = client.importProjectJson(
                "jwt", 3L, "backup.json", "{}".getBytes(StandardCharsets.UTF_8), "rst", "Restored");

        assertEquals("RST", actual.projectKey());
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        String uri = captor.getValue().uri().toString();
        assertTrue(uri.contains("/api/v1/workspaces/3/projects/import/json"));
        assertTrue(uri.contains("projectKey=RST"));
    }
}
