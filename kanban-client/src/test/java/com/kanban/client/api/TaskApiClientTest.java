package com.kanban.client.api;

import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.MoveTaskRequest;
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
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TaskApiClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void createTaskPostsAndParsesTaskDto() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        TaskDto expected = new TaskDto(
                10L, "KAN-1", 3L, 7L, 1L, 2L, "BACKLOG", "Backlog", null,
                "Design schema", null, TaskType.STANDARD, TaskPriority.HIGH, null, null,
                null, BigDecimal.ZERO, 0, null, null, false, 1L, 1L, 0L, Instant.now(), Instant.now(),
                List.of(), List.of(), List.of(), 0, 0, 0, 0, 0, false
        );

        when(response.statusCode()).thenReturn(201);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(expected));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        TaskApiClient client = new TaskApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        TaskDto actual = client.createTask("jwt", 7L, new CreateTaskRequest(
                1L, null, "Design schema", null, TaskType.STANDARD, TaskPriority.HIGH,
                null, null, null, null, null, null, null, null));

        assertEquals("KAN-1", actual.taskKey());
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("http://localhost:8080/api/v1/boards/7/tasks", captor.getValue().uri().toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void moveTaskPostsMovePayload() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        TaskDto expected = new TaskDto(
                10L, "KAN-1", 3L, 7L, 2L, 3L, "TO_DO", "To Do", null,
                "Design schema", null, TaskType.STANDARD, TaskPriority.HIGH, null, null,
                null, BigDecimal.ZERO, 0, null, null, false, 1L, 1L, 1L, Instant.now(), Instant.now(),
                List.of(), List.of(), List.of(), 0, 0, 0, 0, 0, false
        );

        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(expected));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        TaskApiClient client = new TaskApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        TaskDto actual = client.moveTask("jwt", 10L, new MoveTaskRequest(2L, 0, 0L));

        assertEquals("TO_DO", actual.statusCode());
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("http://localhost:8080/api/v1/tasks/10/move", captor.getValue().uri().toString());
    }
}
