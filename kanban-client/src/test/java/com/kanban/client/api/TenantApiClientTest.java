package com.kanban.client.api;

import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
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

class TenantApiClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void listOrganizationsParsesListAndSendsBearerToken() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        List<OrganizationDto> expected = List.of(
                new OrganizationDto(1L, "Acme", "acme", null, false, 10L, 0L, Instant.now(), Instant.now())
        );

        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(expected));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        TenantApiClient client = new TenantApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        List<OrganizationDto> actual = client.listOrganizations("token-123");

        assertEquals(1, actual.size());
        assertEquals("acme", actual.get(0).slug());

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("Bearer token-123", captor.getValue().headers().firstValue("Authorization").orElse(""));
        assertEquals("http://localhost:8080/api/v1/organizations", captor.getValue().uri().toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createProjectPostsToWorkspaceEndpoint() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        ProjectDto expected = new ProjectDto(
                5L, 2L, "KAN", "Kanban Core", null, null, 1L, "alice",
                null, null, BigDecimal.ZERO, false, false, 0L, Instant.now(), Instant.now()
        );

        when(response.statusCode()).thenReturn(201);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(expected));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        TenantApiClient client = new TenantApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        ProjectDto actual = client.createProject("token-123", 2L,
                new CreateProjectRequest("KAN", "Kanban Core", null, null, null, null, null, false));

        assertEquals("KAN", actual.projectKey());

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("http://localhost:8080/api/v1/workspaces/2/projects", captor.getValue().uri().toString());
        assertEquals("POST", captor.getValue().method());
    }
}
