package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.SyncOperationDto;
import com.kanban.common.dto.SyncResultDto;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * HTTP client replaying queued offline mutations against {@code /api/v1/sync/operations}.
 */
public class SyncApiClient {

    private final JsonHttpExecutor http;

    public SyncApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public SyncApiClient(String baseUrl, Duration requestTimeout, HttpClient httpClient, ObjectMapper objectMapper) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public List<SyncResultDto> replayOperations(String accessToken, List<SyncOperationDto> operations) {
        return http.send("POST", "/api/v1/sync/operations", operations, accessToken, new TypeReference<>() {});
    }
}
