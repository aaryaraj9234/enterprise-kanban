package com.kanban.client.api;

import com.kanban.common.dto.AnalyticsOverviewDto;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalyticsApiClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void fetchesAnalyticsWithOptionalDateRangeParams() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        AnalyticsOverviewDto expected = new AnalyticsOverviewDto(
                5L, 12, 6, 1, 1, 50.0, BigDecimal.TEN, BigDecimal.valueOf(8),
                Map.of("DONE", 6L), Map.of("HIGH", 4L), Map.of("dev", 6L)
        );
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(expected));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        AnalyticsApiClient client = new AnalyticsApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        AnalyticsOverviewDto actual = client.getProjectOverview(
                "jwt", 5L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15));

        assertEquals(12, actual.totalTasks());

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        String url = captor.getValue().uri().toString();
        assertTrue(url.endsWith("/api/v1/projects/5/analytics?from=2026-12-01&to=2026-12-15"));
    }
}
