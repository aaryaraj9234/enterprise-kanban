package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.AnalyticsOverviewDto;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;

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
        return getProjectOverview(accessToken, projectId, null, null);
    }

    public AnalyticsOverviewDto getProjectOverview(
            String accessToken, Long projectId, LocalDate from, LocalDate to) {
        StringBuilder path = new StringBuilder("/api/v1/projects/").append(projectId).append("/analytics");
        boolean hasParam = false;
        if (from != null) {
            path.append("?from=").append(from);
            hasParam = true;
        }
        if (to != null) {
            path.append(hasParam ? "&" : "?").append("to=").append(to);
        }
        return http.send("GET", path.toString(), null, accessToken, AnalyticsOverviewDto.class);
    }
}
