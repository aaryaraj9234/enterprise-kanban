package com.kanban.server;

import com.kanban.common.dto.AcceptInvitationRequest;
import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.CreateInvitationRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateTeamRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.DuplicateProjectRequest;
import com.kanban.common.dto.InvitationDto;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.UpdateOrganizationRequest;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.Role;
import com.kanban.server.repository.ActivityLogRepository;
import com.kanban.server.repository.InvitationRepository;
import com.kanban.server.repository.OrganizationRepository;
import com.kanban.server.repository.PasswordResetTokenRepository;
import com.kanban.server.repository.RefreshTokenRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.AuthRateLimitFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class TenantRbacIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ActivityLogRepository activityLogRepository;

    @Autowired
    private InvitationRepository invitationRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AuthRateLimitFilter authRateLimitFilter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        activityLogRepository.deleteAll();
        invitationRepository.deleteAll();
        organizationRepository.deleteAll();
        passwordResetTokenRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        authRateLimitFilter.resetBuckets();
    }

    @Test
    void organizationWorkspaceProjectCrudAndRbacHierarchyWorkEndToEnd() throws Exception {
        // First user is SUPER_ADMIN; second and third are DEVELOPER
        registerUser("platform_admin", "platform@example.com", "StrongPass123!", "Platform Admin");
        AuthResponse orgOwner = registerUser("org_owner", "owner@example.com", "StrongPass123!", "Org Owner");
        AuthResponse outsider = registerUser("outsider", "outsider@example.com", "StrongPass123!", "Outsider User");
        AuthResponse developer = registerUser("dev_user", "dev@example.com", "StrongPass123!", "Dev User");

        String ownerBearer = "Bearer " + orgOwner.accessToken();
        String outsiderBearer = "Bearer " + outsider.accessToken();
        String devBearer = "Bearer " + developer.accessToken();

        // Create organization
        MvcResult orgRes = mockMvc.perform(post("/api/v1/organizations")
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateOrganizationRequest("Acme Engineering", "acme-eng", "{\"timezone\":\"UTC\"}"))))
                .andExpect(status().isCreated())
                .andReturn();
        OrganizationDto org = objectMapper.readValue(orgRes.getResponse().getContentAsString(), OrganizationDto.class);
        assertEquals("acme-eng", org.slug());

        // Outsider cannot view org or create workspace
        mockMvc.perform(get("/api/v1/organizations/" + org.id())
                        .header(HttpHeaders.AUTHORIZATION, outsiderBearer))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/organizations/" + org.id() + "/workspaces")
                        .header(HttpHeaders.AUTHORIZATION, outsiderBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateWorkspaceRequest("Blocked WS", "No access", null))))
                .andExpect(status().isForbidden());

        // Optimistic version conflict check on org update
        mockMvc.perform(put("/api/v1/organizations/" + org.id())
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateOrganizationRequest("Acme Engineering Updated", null, 999L))))
                .andExpect(status().isConflict());

        // Create workspace & team
        MvcResult wsRes = mockMvc.perform(post("/api/v1/organizations/" + org.id() + "/workspaces")
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateWorkspaceRequest("Core Platform", "Backend & Desktop", null))))
                .andExpect(status().isCreated())
                .andReturn();
        WorkspaceDto ws = objectMapper.readValue(wsRes.getResponse().getContentAsString(), WorkspaceDto.class);

        mockMvc.perform(post("/api/v1/organizations/" + org.id() + "/teams")
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTeamRequest("Security Guild", "Auth & RBAC"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Security Guild"));

        // Create project, duplicate it, archive and restore
        MvcResult projRes = mockMvc.perform(post("/api/v1/workspaces/" + ws.id() + "/projects")
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateProjectRequest(
                                        "KAN",
                                        "Kanban Core",
                                        "Main board project",
                                        "Ship v1",
                                        orgOwner.user().id(),
                                        LocalDate.of(2026, 12, 1),
                                        LocalDate.of(2026, 12, 31),
                                        true
                                ))))
                .andExpect(status().isCreated())
                .andReturn();
        ProjectDto project = objectMapper.readValue(projRes.getResponse().getContentAsString(), ProjectDto.class);
        assertEquals("KAN", project.projectKey());
        assertTrue(project.template());

        MvcResult dupRes = mockMvc.perform(post("/api/v1/projects/" + project.id() + "/duplicate")
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DuplicateProjectRequest("KAN2", "Kanban Clone"))))
                .andExpect(status().isCreated())
                .andReturn();
        ProjectDto cloned = objectMapper.readValue(dupRes.getResponse().getContentAsString(), ProjectDto.class);
        assertFalse(cloned.template());

        // Assign dev_user as VIEWER on the original project (and org VIEWER)
        mockMvc.perform(put("/api/v1/organizations/" + org.id() + "/members")
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AssignMemberRoleRequest(developer.user().id(), Role.VIEWER))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/projects/" + project.id() + "/members")
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AssignMemberRoleRequest(developer.user().id(), Role.VIEWER))))
                .andExpect(status().isOk());

        // VIEWER can read project, cannot archive it
        mockMvc.perform(get("/api/v1/projects/" + project.id())
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/projects/" + project.id() + "/archive")
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isForbidden());

        // Org activity log contains organization, workspace, team, project, and membership events
        mockMvc.perform(get("/api/v1/organizations/" + org.id() + "/activity")
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(7)));
    }

    @Test
    void tokenizedInvitationOnboardsTargetUserIntoProject() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse owner = registerUser("inviter", "inviter@example.com", "StrongPass123!", "Inviter");
        AuthResponse invitee = registerUser("invitee", "invitee@example.com", "StrongPass123!", "Invitee");
        AuthResponse wrongUser = registerUser("wrong", "wrong@example.com", "StrongPass123!", "Wrong User");

        String ownerBearer = "Bearer " + owner.accessToken();

        OrganizationDto org = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/organizations")
                                .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateOrganizationRequest("Beta Org", null, null))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                OrganizationDto.class
        );

        WorkspaceDto ws = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/organizations/" + org.id() + "/workspaces")
                                .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateWorkspaceRequest("Product", null, null))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                WorkspaceDto.class
        );

        ProjectDto project = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/workspaces/" + ws.id() + "/projects")
                                .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateProjectRequest("BETA", "Beta Board", null, null, null, null, null, false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                ProjectDto.class
        );

        InvitationDto invitation = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/organizations/" + org.id() + "/invitations")
                                .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateInvitationRequest("invitee@example.com", Role.DEVELOPER, ws.id(), project.id()))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                InvitationDto.class
        );
        assertNotNull(invitation.devInvitationToken());

        // Wrong user email cannot accept invitation
        mockMvc.perform(post("/api/v1/invitations/accept")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wrongUser.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AcceptInvitationRequest(invitation.devInvitationToken()))))
                .andExpect(status().isForbidden());

        // Target user accepts and immediately gains access to the project
        mockMvc.perform(post("/api/v1/invitations/accept")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + invitee.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AcceptInvitationRequest(invitation.devInvitationToken()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        mockMvc.perform(get("/api/v1/projects/" + project.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + invitee.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectKey").value("BETA"));
    }

    private AuthResponse registerUser(String username, String email, String password, String fullName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(username, email, password, fullName))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponse.class);
    }
}
