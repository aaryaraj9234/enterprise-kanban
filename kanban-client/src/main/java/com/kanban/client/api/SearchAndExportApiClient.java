package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.CreateSavedFilterRequest;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.SavedFilterDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.enums.TaskPriority;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/**
 * HTTP client for dynamic task search and CSV/PDF project exports.
 */
public class SearchAndExportApiClient {

    private final JsonHttpExecutor http;

    public SearchAndExportApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public SearchAndExportApiClient(
            String baseUrl,
            Duration requestTimeout,
            HttpClient httpClient,
            ObjectMapper objectMapper
    ) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public PagedTaskResponse searchProjectTasks(
            String accessToken,
            Long projectId,
            String query,
            TaskPriority priority,
            int page,
            int size
    ) {
        return searchProjectTasks(accessToken, projectId, query, priority, null, false, page, size);
    }

    public PagedTaskResponse searchProjectTasks(
            String accessToken,
            Long projectId,
            String query,
            TaskPriority priority,
            LocalDate dueBefore,
            boolean includeArchived,
            int page,
            int size
    ) {
        StringBuilder path = new StringBuilder("/api/v1/projects/")
                .append(projectId)
                .append("/tasks/search?page=").append(page)
                .append("&size=").append(size)
                .append("&includeArchived=").append(includeArchived);
        if (query != null && !query.isBlank()) {
            path.append("&query=").append(URLEncoder.encode(query.trim(), StandardCharsets.UTF_8));
        }
        if (priority != null) {
            path.append("&priority=").append(priority.name());
        }
        if (dueBefore != null) {
            path.append("&dueBefore=").append(dueBefore);
        }
        return http.send("GET", path.toString(), null, accessToken, PagedTaskResponse.class);
    }

    public byte[] exportCsv(String accessToken, Long projectId) {
        return http.sendBytes("GET", "/api/v1/projects/" + projectId + "/export/csv", accessToken);
    }

    public byte[] exportPdf(String accessToken, Long projectId) {
        return http.sendBytes("GET", "/api/v1/projects/" + projectId + "/export/pdf", accessToken);
    }

    public byte[] exportJson(String accessToken, Long projectId) {
        return http.sendBytes("GET", "/api/v1/projects/" + projectId + "/export/json", accessToken);
    }

    public ProjectDto importProjectJson(
            String accessToken,
            Long workspaceId,
            String filename,
            byte[] jsonBytes,
            String projectKey,
            String projectName
    ) {
        StringBuilder path = new StringBuilder("/api/v1/workspaces/")
                .append(workspaceId)
                .append("/projects/import/json");
        String sep = "?";
        if (projectKey != null && !projectKey.isBlank()) {
            path.append(sep).append("projectKey=")
                    .append(URLEncoder.encode(projectKey.trim().toUpperCase(), StandardCharsets.UTF_8));
            sep = "&";
        }
        if (projectName != null && !projectName.isBlank()) {
            path.append(sep).append("projectName=")
                    .append(URLEncoder.encode(projectName.trim(), StandardCharsets.UTF_8));
        }
        return http.sendMultipartFile(
                path.toString(),
                "file",
                filename,
                "application/json",
                jsonBytes,
                accessToken,
                ProjectDto.class
        );
    }

    public List<TaskDto> importCsv(
            String accessToken,
            Long projectId,
            Long boardId,
            String filename,
            byte[] csvBytes
    ) {
        TaskDto[] created = http.sendMultipartFile(
                "/api/v1/projects/" + projectId + "/boards/" + boardId + "/import/csv",
                "file",
                filename,
                "text/csv",
                csvBytes,
                accessToken,
                TaskDto[].class
        );
        return created != null ? Arrays.asList(created) : List.of();
    }

    public List<SavedFilterDto> listSavedFilters(String accessToken) {
        return http.send("GET", "/api/v1/filters", null, accessToken, new TypeReference<>() {});
    }

    public SavedFilterDto createSavedFilter(String accessToken, CreateSavedFilterRequest request) {
        return http.send("POST", "/api/v1/filters", request, accessToken, SavedFilterDto.class);
    }

    public void deleteSavedFilter(String accessToken, Long filterId) {
        http.send("DELETE", "/api/v1/filters/" + filterId, null, accessToken, Void.class);
    }
}
