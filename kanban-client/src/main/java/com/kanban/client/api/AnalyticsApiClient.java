package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.AnalyticsOverviewDto;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * HTTP client for project analytics KPI endpoints.
 */
public class AnalyticsApiClient {

    private final JsonHttpExecutor http;

    public AnalyticsApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public AnalyticsApiClient(String baseUrl, Duration requestTimeout, HttpClient httpClient, ObjectMapper objectMapper) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public AnalyticsOverviewDto getProjectOverview(String accessToken, Long projectId) {
        return http.send("GET", "/api/v1/projects/" + projectId + "/analytics", null, accessToken,
                AnalyticsOverviewDto.class);
    }
}
