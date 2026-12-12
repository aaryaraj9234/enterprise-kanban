package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.CommentDto;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.CreateDependencyRequest;
import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.common.dto.TimeEntryDto;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * HTTP client for task comments, dependencies, live timers, manual work logs, and personal timesheets.
 */
public class CollaborationApiClient {

    private final JsonHttpExecutor http;

    public CollaborationApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public CollaborationApiClient(String baseUrl, Duration requestTimeout, HttpClient httpClient, ObjectMapper objectMapper) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public List<CommentDto> listComments(String accessToken, Long taskId) {
        return http.send("GET", "/api/v1/tasks/" + taskId + "/comments", null, accessToken, new TypeReference<>() {});
    }

    public CommentDto addComment(String accessToken, Long taskId, CreateCommentRequest request) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/comments", request, accessToken, CommentDto.class);
    }

    public List<TaskDependencyDto> listTaskDependencies(String accessToken, Long taskId) {
        return http.send("GET", "/api/v1/tasks/" + taskId + "/dependencies", null, accessToken, new TypeReference<>() {});
    }

    public TaskDependencyDto createDependency(String accessToken, CreateDependencyRequest request) {
        return http.send("POST", "/api/v1/dependencies", request, accessToken, TaskDependencyDto.class);
    }

    public void deleteDependency(String accessToken, Long dependencyId) {
        http.send("DELETE", "/api/v1/dependencies/" + dependencyId, null, accessToken, Void.class);
    }

    public List<TimeEntryDto> listTaskTimeEntries(String accessToken, Long taskId) {
        return http.send("GET", "/api/v1/tasks/" + taskId + "/time-entries", null, accessToken, new TypeReference<>() {});
    }

    public TimeEntryDto startTimer(String accessToken, Long taskId) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/timer/start", null, accessToken, TimeEntryDto.class);
    }

    public TimeEntryDto stopTimer(String accessToken, Long taskId) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/timer/stop", null, accessToken, TimeEntryDto.class);
    }

    public TimeEntryDto logManualTime(String accessToken, Long taskId, ManualTimeEntryRequest request) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/time-entries", request, accessToken, TimeEntryDto.class);
    }

    public List<TimeEntryDto> getMyTimesheet(String accessToken) {
        return http.send("GET", "/api/v1/timesheets/me", null, accessToken, new TypeReference<>() {});
    }
}
