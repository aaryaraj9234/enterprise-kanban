package com.kanban.client.api;

import com.kanban.common.dto.CreateInvitationRequest;
import com.kanban.common.dto.CreateLabelRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.HealthStatusDto;
import com.kanban.common.dto.InvitationDto;
import com.kanban.common.dto.LabelDto;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.UpdateProjectRequest;
import com.kanban.common.dto.UpdateWorkspaceRequest;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.Role;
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

    @Test
    @SuppressWarnings("unchecked")
    void createsInvitationAndProjectLabel() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> inviteResp = mock(HttpResponse.class);
        HttpResponse<String> labelResp = mock(HttpResponse.class);

        InvitationDto inv = new InvitationDto(1L, 10L, null, null, "new@acme.com", Role.DEVELOPER,
                "PENDING", Instant.now().plusSeconds(3600), 1L, Instant.now(), "dev-tok");
        LabelDto label = new LabelDto(3L, 5L, "Security", "#EF4444");

        when(inviteResp.statusCode()).thenReturn(201);
        when(inviteResp.body()).thenReturn(objectMapper.writeValueAsString(inv));
        when(labelResp.statusCode()).thenReturn(201);
        when(labelResp.body()).thenReturn(objectMapper.writeValueAsString(label));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(inviteResp, labelResp);

        TenantApiClient client = new TenantApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        InvitationDto createdInv = client.createInvitation("token-123", 10L,
                new CreateInvitationRequest("new@acme.com", Role.DEVELOPER, null, null));
        LabelDto createdLabel = client.createProjectLabel("token-123", 5L,
                new CreateLabelRequest("Security", "#EF4444"));

        assertEquals("dev-tok", createdInv.devInvitationToken());
        assertEquals("Security", createdLabel.name());
    }

    @Test
    @SuppressWarnings("unchecked")
    void updatesProjectAndChecksHealth() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> updateResp = mock(HttpResponse.class);
        HttpResponse<String> healthResp = mock(HttpResponse.class);

        ProjectDto updated = new ProjectDto(
                5L, 2L, "KAN", "Kanban Core V2", "Desc", "Release Q4", 1L, "alice",
                null, null, BigDecimal.valueOf(45), false, false, 1L, Instant.now(), Instant.now()
        );
        HealthStatusDto health = new HealthStatusDto("enterprise-kanban-server", "UP", "0.1.0", Instant.now());

        when(updateResp.statusCode()).thenReturn(200);
        when(updateResp.body()).thenReturn(objectMapper.writeValueAsString(updated));
        when(healthResp.statusCode()).thenReturn(200);
        when(healthResp.body()).thenReturn(objectMapper.writeValueAsString(health));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(updateResp, healthResp);

        TenantApiClient client = new TenantApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        ProjectDto actualProj = client.updateProject("token-123", 5L,
                new UpdateProjectRequest("Kanban Core V2", "Desc", "Release Q4", 1L, null, null,
                        BigDecimal.valueOf(45), false, 0L));
        HealthStatusDto actualHealth = client.checkHealth();

        assertEquals("Kanban Core V2", actualProj.name());
        assertEquals("UP", actualHealth.status());
    }

    @Test
    @SuppressWarnings("unchecked")
    void updatesAndArchivesWorkspace() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> updateResp = mock(HttpResponse.class);
        HttpResponse<String> archiveResp = mock(HttpResponse.class);

        WorkspaceDto updated = new WorkspaceDto(2L, 1L, "Engineering V2", "Core R&D", "{}", false, 1L,
                Instant.now(), Instant.now());
        WorkspaceDto archived = new WorkspaceDto(2L, 1L, "Engineering V2", "Core R&D", "{}", true, 2L,
                Instant.now(), Instant.now());

        when(updateResp.statusCode()).thenReturn(200);
        when(updateResp.body()).thenReturn(objectMapper.writeValueAsString(updated));
        when(archiveResp.statusCode()).thenReturn(200);
        when(archiveResp.body()).thenReturn(objectMapper.writeValueAsString(archived));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(updateResp, archiveResp);

        TenantApiClient client = new TenantApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        WorkspaceDto u = client.updateWorkspace("token-123", 2L,
                new UpdateWorkspaceRequest("Engineering V2", "Core R&D", "{}", 0L));
        WorkspaceDto a = client.setWorkspaceArchived("token-123", 2L, true);

        assertEquals("Engineering V2", u.name());
        assertEquals(true, a.archived());
    }
}
