package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.BulkTaskActionRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.UpdateTaskRequest;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * HTTP client for Kanban task CRUD and move endpoints.
 */
public class TaskApiClient {

    private final JsonHttpExecutor http;

    public TaskApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public TaskApiClient(String baseUrl, Duration requestTimeout, HttpClient httpClient, ObjectMapper objectMapper) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public List<TaskDto> listBoardTasks(String accessToken, Long boardId, boolean includeArchived) {
        return http.send("GET", "/api/v1/boards/" + boardId + "/tasks?includeArchived=" + includeArchived,
                null, accessToken, new TypeReference<>() {});
    }

    public TaskDto createTask(String accessToken, Long boardId, CreateTaskRequest request) {
        return http.send("POST", "/api/v1/boards/" + boardId + "/tasks", request, accessToken, TaskDto.class);
    }

    public TaskDto updateTask(String accessToken, Long taskId, UpdateTaskRequest request) {
        return http.send("PUT", "/api/v1/tasks/" + taskId, request, accessToken, TaskDto.class);
    }

    public TaskDto moveTask(String accessToken, Long taskId, MoveTaskRequest request) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/move", request, accessToken, TaskDto.class);
    }

    public TaskDto setArchived(String accessToken, Long taskId, boolean archived) {
        String action = archived ? "archive" : "restore";
        return http.send("POST", "/api/v1/tasks/" + taskId + "/" + action, null, accessToken, TaskDto.class);
    }

    public TaskDto duplicateTask(String accessToken, Long taskId) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/duplicate", null, accessToken, TaskDto.class);
    }

    public List<TaskDto> bulkAction(String accessToken, Long projectId, BulkTaskActionRequest request) {
        return http.send("POST", "/api/v1/projects/" + projectId + "/tasks/bulk", request, accessToken,
                new TypeReference<>() {});
    }
}
