package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.AcceptInvitationRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.DuplicateProjectRequest;
import com.kanban.common.dto.InvitationDto;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.WorkspaceDto;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * HTTP client for organization, workspace, project, and invitation REST endpoints.
 */
public class TenantApiClient {

    private final JsonHttpExecutor http;

    public TenantApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public TenantApiClient(String baseUrl, Duration requestTimeout, HttpClient httpClient, ObjectMapper objectMapper) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public List<OrganizationDto> listOrganizations(String accessToken) {
        return http.send("GET", "/api/v1/organizations", null, accessToken, new TypeReference<>() {});
    }

    public OrganizationDto createOrganization(String accessToken, CreateOrganizationRequest request) {
        return http.send("POST", "/api/v1/organizations", request, accessToken, OrganizationDto.class);
    }

    public List<WorkspaceDto> listWorkspaces(String accessToken, Long orgId) {
        return http.send("GET", "/api/v1/organizations/" + orgId + "/workspaces", null, accessToken,
                new TypeReference<>() {});
    }

    public WorkspaceDto createWorkspace(String accessToken, Long orgId, CreateWorkspaceRequest request) {
        return http.send("POST", "/api/v1/organizations/" + orgId + "/workspaces", request, accessToken,
                WorkspaceDto.class);
    }

    public List<ProjectDto> listProjects(String accessToken, Long workspaceId, boolean includeArchived) {
        return http.send("GET", "/api/v1/workspaces/" + workspaceId + "/projects?includeArchived=" + includeArchived,
                null, accessToken, new TypeReference<>() {});
    }

    public ProjectDto createProject(String accessToken, Long workspaceId, CreateProjectRequest request) {
        return http.send("POST", "/api/v1/workspaces/" + workspaceId + "/projects", request, accessToken,
                ProjectDto.class);
    }

    public ProjectDto duplicateProject(String accessToken, Long projectId, DuplicateProjectRequest request) {
        return http.send("POST", "/api/v1/projects/" + projectId + "/duplicate", request, accessToken,
                ProjectDto.class);
    }

    public ProjectDto setProjectArchived(String accessToken, Long projectId, boolean archived) {
        String action = archived ? "archive" : "restore";
        return http.send("POST", "/api/v1/projects/" + projectId + "/" + action, null, accessToken,
                ProjectDto.class);
    }

    public InvitationDto acceptInvitation(String accessToken, AcceptInvitationRequest request) {
        return http.send("POST", "/api/v1/invitations/accept", request, accessToken, InvitationDto.class);
    }
}
