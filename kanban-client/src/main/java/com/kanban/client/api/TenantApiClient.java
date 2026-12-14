package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.AcceptInvitationRequest;
import com.kanban.common.dto.ActivityLogDto;
import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.CreateInvitationRequest;
import com.kanban.common.dto.CreateLabelRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateTeamRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.DuplicateProjectRequest;
import com.kanban.common.dto.HealthStatusDto;
import com.kanban.common.dto.InvitationDto;
import com.kanban.common.dto.LabelDto;
import com.kanban.common.dto.MemberDto;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.TeamDto;
import com.kanban.common.dto.UpdateProjectRequest;
import com.kanban.common.dto.UpdateWorkspaceRequest;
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

    public List<MemberDto> listOrgMembers(String accessToken, Long orgId) {
        return http.send("GET", "/api/v1/organizations/" + orgId + "/members", null, accessToken,
                new TypeReference<>() {});
    }

    public MemberDto assignOrgMemberRole(String accessToken, Long orgId, AssignMemberRoleRequest request) {
        return http.send("PUT", "/api/v1/organizations/" + orgId + "/members", request, accessToken, MemberDto.class);
    }

    public void removeOrgMember(String accessToken, Long orgId, Long userId) {
        http.send("DELETE", "/api/v1/organizations/" + orgId + "/members/" + userId, null, accessToken, Void.class);
    }

    public List<TeamDto> listTeams(String accessToken, Long orgId) {
        return http.send("GET", "/api/v1/organizations/" + orgId + "/teams", null, accessToken,
                new TypeReference<>() {});
    }

    public TeamDto createTeam(String accessToken, Long orgId, CreateTeamRequest request) {
        return http.send("POST", "/api/v1/organizations/" + orgId + "/teams", request, accessToken, TeamDto.class);
    }

    public TeamDto addTeamMember(String accessToken, Long orgId, Long teamId, Long userId) {
        return http.send("POST", "/api/v1/organizations/" + orgId + "/teams/" + teamId + "/members/" + userId,
                null, accessToken, TeamDto.class);
    }

    public TeamDto removeTeamMember(String accessToken, Long orgId, Long teamId, Long userId) {
        return http.send("DELETE", "/api/v1/organizations/" + orgId + "/teams/" + teamId + "/members/" + userId,
                null, accessToken, TeamDto.class);
    }

    public List<InvitationDto> listInvitations(String accessToken, Long orgId) {
        return http.send("GET", "/api/v1/organizations/" + orgId + "/invitations", null, accessToken,
                new TypeReference<>() {});
    }

    public InvitationDto createInvitation(String accessToken, Long orgId, CreateInvitationRequest request) {
        return http.send("POST", "/api/v1/organizations/" + orgId + "/invitations", request, accessToken,
                InvitationDto.class);
    }

    public void revokeInvitation(String accessToken, Long orgId, Long invitationId) {
        http.send("DELETE", "/api/v1/organizations/" + orgId + "/invitations/" + invitationId,
                null, accessToken, Void.class);
    }

    public List<ActivityLogDto> listOrgActivity(String accessToken, Long orgId, int page, int size) {
        return http.send("GET", "/api/v1/organizations/" + orgId + "/activity?page=" + page + "&size=" + size,
                null, accessToken, new TypeReference<>() {});
    }

    public List<LabelDto> listProjectLabels(String accessToken, Long projectId) {
        return http.send("GET", "/api/v1/projects/" + projectId + "/labels", null, accessToken,
                new TypeReference<>() {});
    }

    public LabelDto createProjectLabel(String accessToken, Long projectId, CreateLabelRequest request) {
        return http.send("POST", "/api/v1/projects/" + projectId + "/labels", request, accessToken, LabelDto.class);
    }

    public void deleteProjectLabel(String accessToken, Long projectId, Long labelId) {
        http.send("DELETE", "/api/v1/projects/" + projectId + "/labels/" + labelId, null, accessToken, Void.class);
    }

    public ProjectDto updateProject(String accessToken, Long projectId, UpdateProjectRequest request) {
        return http.send("PUT", "/api/v1/projects/" + projectId, request, accessToken, ProjectDto.class);
    }

    public List<MemberDto> listProjectMembers(String accessToken, Long projectId) {
        return http.send("GET", "/api/v1/projects/" + projectId + "/members", null, accessToken,
                new TypeReference<>() {});
    }

    public MemberDto assignProjectMemberRole(String accessToken, Long projectId, AssignMemberRoleRequest request) {
        return http.send("PUT", "/api/v1/projects/" + projectId + "/members", request, accessToken, MemberDto.class);
    }

    public void removeProjectMember(String accessToken, Long projectId, Long userId) {
        http.send("DELETE", "/api/v1/projects/" + projectId + "/members/" + userId, null, accessToken, Void.class);
    }

    public List<ActivityLogDto> listProjectActivity(String accessToken, Long projectId, int page, int size) {
        return http.send("GET", "/api/v1/projects/" + projectId + "/activity?page=" + page + "&size=" + size,
                null, accessToken, new TypeReference<>() {});
    }

    public HealthStatusDto checkHealth() {
        return http.send("GET", "/api/v1/health", null, null, HealthStatusDto.class);
    }

    public WorkspaceDto updateWorkspace(String accessToken, Long workspaceId, UpdateWorkspaceRequest request) {
        return http.send("PUT", "/api/v1/workspaces/" + workspaceId, request, accessToken, WorkspaceDto.class);
    }

    public WorkspaceDto setWorkspaceArchived(String accessToken, Long workspaceId, boolean archived) {
        String action = archived ? "archive" : "restore";
        return http.send("POST", "/api/v1/workspaces/" + workspaceId + "/" + action, null, accessToken,
                WorkspaceDto.class);
    }

    public List<MemberDto> listWorkspaceMembers(String accessToken, Long workspaceId) {
        return http.send("GET", "/api/v1/workspaces/" + workspaceId + "/members", null, accessToken,
                new TypeReference<>() {});
    }

    public MemberDto assignWorkspaceMemberRole(String accessToken, Long workspaceId, AssignMemberRoleRequest request) {
        return http.send("PUT", "/api/v1/workspaces/" + workspaceId + "/members", request, accessToken, MemberDto.class);
    }

    public void removeWorkspaceMember(String accessToken, Long workspaceId, Long userId) {
        http.send("DELETE", "/api/v1/workspaces/" + workspaceId + "/members/" + userId, null, accessToken, Void.class);
    }
}
