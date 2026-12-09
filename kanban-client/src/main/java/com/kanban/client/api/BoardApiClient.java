package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.DuplicateBoardRequest;
import com.kanban.common.dto.ReorderBoardColumnsRequest;
import com.kanban.common.dto.UpdateBoardColumnRequest;
import com.kanban.common.dto.WorkflowDto;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * HTTP client for project workflow and Kanban board REST endpoints.
 */
public class BoardApiClient {

    private final JsonHttpExecutor http;

    public BoardApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public BoardApiClient(String baseUrl, Duration requestTimeout, HttpClient httpClient, ObjectMapper objectMapper) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public List<WorkflowDto> listWorkflows(String accessToken, Long projectId) {
        return http.send("GET", "/api/v1/projects/" + projectId + "/workflows", null, accessToken,
                new TypeReference<>() {});
    }

    public List<BoardDto> listBoards(String accessToken, Long projectId, boolean includeArchived) {
        return http.send("GET", "/api/v1/projects/" + projectId + "/boards?includeArchived=" + includeArchived,
                null, accessToken, new TypeReference<>() {});
    }

    public BoardDto createBoard(String accessToken, Long projectId, CreateBoardRequest request) {
        return http.send("POST", "/api/v1/projects/" + projectId + "/boards", request, accessToken, BoardDto.class);
    }

    public BoardDto getBoard(String accessToken, Long boardId) {
        return http.send("GET", "/api/v1/boards/" + boardId, null, accessToken, BoardDto.class);
    }

    public BoardColumnDto updateColumn(
            String accessToken,
            Long boardId,
            Long columnId,
            UpdateBoardColumnRequest request
    ) {
        return http.send("PUT", "/api/v1/boards/" + boardId + "/columns/" + columnId, request, accessToken,
                BoardColumnDto.class);
    }

    public BoardDto reorderColumns(String accessToken, Long boardId, ReorderBoardColumnsRequest request) {
        return http.send("PUT", "/api/v1/boards/" + boardId + "/columns/reorder", request, accessToken, BoardDto.class);
    }

    public BoardDto duplicateBoard(String accessToken, Long boardId, DuplicateBoardRequest request) {
        return http.send("POST", "/api/v1/boards/" + boardId + "/duplicate", request, accessToken, BoardDto.class);
    }

    public BoardDto setArchived(String accessToken, Long boardId, boolean archived) {
        String action = archived ? "archive" : "restore";
        return http.send("POST", "/api/v1/boards/" + boardId + "/" + action, null, accessToken, BoardDto.class);
    }
}
