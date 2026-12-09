package com.kanban.server;

import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateWorkflowRequest;
import com.kanban.common.dto.CreateWorkflowStatusRequest;
import com.kanban.common.dto.CreateWorkflowTransitionRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.DuplicateBoardRequest;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.ReorderBoardColumnsRequest;
import com.kanban.common.dto.UpdateBoardColumnRequest;
import com.kanban.common.dto.WorkflowDto;
import com.kanban.common.dto.WorkflowStatusDto;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.WorkflowStatusCategory;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ForbiddenException;
import com.kanban.server.model.BoardColumnEntity;
import com.kanban.server.repository.ActivityLogRepository;
import com.kanban.server.repository.BoardColumnRepository;
import com.kanban.server.repository.BoardRepository;
import com.kanban.server.repository.OrganizationRepository;
import com.kanban.server.repository.PasswordResetTokenRepository;
import com.kanban.server.repository.RefreshTokenRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.repository.WorkflowRepository;
import com.kanban.server.security.AuthRateLimitFilter;
import com.kanban.server.service.WorkflowEngine;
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

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class WorkflowAndBoardIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WorkflowEngine workflowEngine;

    @Autowired
    private BoardColumnRepository boardColumnRepository;

    @Autowired
    private BoardRepository boardRepository;

    @Autowired
    private WorkflowRepository workflowRepository;

    @Autowired
    private ActivityLogRepository activityLogRepository;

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
        boardRepository.deleteAll();
        workflowRepository.deleteAll();
        activityLogRepository.deleteAll();
        organizationRepository.deleteAll();
        passwordResetTokenRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        authRateLimitFilter.resetBuckets();
    }

    @Test
    void boardAutoProvisionsDefaultWorkflowAndSupportsReorderWipDuplicationAndArchive() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse manager = registerUser("pm_user", "pm@example.com", "StrongPass123!", "PM User");
        AuthResponse viewer = registerUser("viewer_user", "viewer@example.com", "StrongPass123!", "Viewer User");
        String pmBearer = "Bearer " + manager.accessToken();

        ProjectDto project = createProject(pmBearer, "KAN");

        mockMvc.perform(put("/api/v1/projects/" + project.id() + "/members")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssignMemberRoleRequest(viewer.user().id(), Role.VIEWER))))
                .andExpect(status().isOk());

        // Viewer cannot create boards
        mockMvc.perform(post("/api/v1/projects/" + project.id() + "/boards")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateBoardRequest("Viewer Board", null, false))))
                .andExpect(status().isForbidden());

        // Creating a board without workflowId provisions the 6-status default workflow and 6 columns
        MvcResult boardRes = mockMvc.perform(post("/api/v1/projects/" + project.id() + "/boards")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateBoardRequest("Sprint 1 Board", null, true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.columns", hasSize(6)))
                .andReturn();
        BoardDto board = objectMapper.readValue(boardRes.getResponse().getContentAsString(), BoardDto.class);
        assertEquals("BACKLOG", board.columns().get(0).statusCode());
        assertEquals("DONE", board.columns().get(5).statusCode());

        // Set WIP limit on In Progress column
        BoardColumnDto inProgressCol = board.columns().get(2);
        mockMvc.perform(put("/api/v1/boards/" + board.id() + "/columns/" + inProgressCol.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateBoardColumnRequest("Active Work", 3, inProgressCol.version()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Active Work"))
                .andExpect(jsonPath("$.wipLimit").value(3));

        // Stale version fails with 409 Conflict
        mockMvc.perform(put("/api/v1/boards/" + board.id() + "/columns/" + inProgressCol.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateBoardColumnRequest("Stale", 5, inProgressCol.version()))))
                .andExpect(status().isConflict());

        // Reorder columns (reverse order) without uk_board_col_order collision
        List<Long> reversedIds = board.columns().stream().map(BoardColumnDto::id).toList().reversed();
        mockMvc.perform(put("/api/v1/boards/" + board.id() + "/columns/reorder")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReorderBoardColumnsRequest(reversedIds))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[0].statusCode").value("DONE"))
                .andExpect(jsonPath("$.columns[5].statusCode").value("BACKLOG"));

        // Duplicate board preserves columns and WIP limits
        mockMvc.perform(post("/api/v1/boards/" + board.id() + "/duplicate")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DuplicateBoardRequest("Sprint 2 Board"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.columns", hasSize(6)))
                .andExpect(jsonPath("$.columns[3].wipLimit").value(3));

        // Archive & restore board
        mockMvc.perform(post("/api/v1/boards/" + board.id() + "/archive")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(true));

        mockMvc.perform(post("/api/v1/boards/" + board.id() + "/restore")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(false));
    }

    @Test
    void customWorkflowAndWorkflowEngineEnforceTransitionsApprovalsConditionsAndWipLimits() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse manager = registerUser("wf_pm", "wf_pm@example.com", "StrongPass123!", "Workflow PM");
        String bearer = "Bearer " + manager.accessToken();

        ProjectDto project = createProject(bearer, "WF");

        WorkflowDto wf = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/workflows")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateWorkflowRequest("Strict Release Flow", false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                WorkflowDto.class
        );

        WorkflowStatusDto ready = addStatus(bearer, wf.id(), "READY", "Ready", WorkflowStatusCategory.TODO, "#3B82F6", 0, false);
        WorkflowStatusDto release = addStatus(bearer, wf.id(), "RELEASE", "Release", WorkflowStatusCategory.DONE, "#10B981", 1, true);
        WorkflowStatusDto unused = addStatus(bearer, wf.id(), "UNUSED", "Unused", WorkflowStatusCategory.TODO, "#64748B", 2, false);

        mockMvc.perform(post("/api/v1/workflows/" + wf.id() + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateWorkflowTransitionRequest(ready.id(), release.id(), true, "REQUIRE_ASSIGNEE"))))
                .andExpect(status().isCreated());

        BoardDto board = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/boards")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateBoardRequest("Release Board", wf.id(), false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                BoardDto.class
        );

        BoardColumnDto readyCol = board.columns().get(0);
        BoardColumnDto releaseCol = board.columns().get(1);

        // Cannot delete status mapped to a board column
        mockMvc.perform(delete("/api/v1/workflows/" + wf.id() + "/statuses/" + ready.id())
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isConflict());

        // Set WIP limit = 1 on Release column
        mockMvc.perform(put("/api/v1/boards/" + board.id() + "/columns/" + releaseCol.id())
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateBoardColumnRequest("Release", 1, releaseCol.version()))))
                .andExpect(status().isOk());

        BoardColumnEntity releaseColEntity = boardColumnRepository.findById(releaseCol.id()).orElseThrow();
        BoardColumnEntity readyColEntity = boardColumnRepository.findById(readyCol.id()).orElseThrow();

        // 1. Disallowed reverse transition (RELEASE -> READY)
        assertThrows(IllegalArgumentException.class, () ->
                workflowEngine.validateMove(wf.id(), release.id(), readyColEntity, Role.PROJECT_MANAGER, 0, Map.of()));

        // 2. Approval gate rejects DEVELOPER
        assertThrows(ForbiddenException.class, () ->
                workflowEngine.validateMove(wf.id(), ready.id(), releaseColEntity, Role.DEVELOPER, 0,
                        Map.of("REQUIRE_ASSIGNEE", true)));

        // 3. Condition gate rejects missing assignee
        assertThrows(IllegalArgumentException.class, () ->
                workflowEngine.validateMove(wf.id(), ready.id(), releaseColEntity, Role.TEAM_LEADER, 0, Map.of()));

        // 4. WIP limit rejects move when target already at limit
        assertThrows(ConflictException.class, () ->
                workflowEngine.validateMove(wf.id(), ready.id(), releaseColEntity, Role.TEAM_LEADER, 1,
                        Map.of("REQUIRE_ASSIGNEE", true)));

        // 5. Valid move passes
        workflowEngine.validateMove(wf.id(), ready.id(), releaseColEntity, Role.TEAM_LEADER, 0,
                Map.of("REQUIRE_ASSIGNEE", true));
        assertTrue(unused.id() > 0);
    }

    private WorkflowStatusDto addStatus(
            String bearer,
            Long wfId,
            String code,
            String name,
            WorkflowStatusCategory category,
            String colorHex,
            int sortOrder,
            boolean terminal
    ) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/workflows/" + wfId + "/statuses")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateWorkflowStatusRequest(code, name, category, colorHex, sortOrder, terminal))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readValue(res.getResponse().getContentAsString(), WorkflowStatusDto.class);
    }

    private ProjectDto createProject(String bearer, String key) throws Exception {
        OrganizationDto org = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/organizations")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateOrganizationRequest("Org " + key, null, null))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                OrganizationDto.class
        );
        WorkspaceDto ws = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/organizations/" + org.id() + "/workspaces")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateWorkspaceRequest("WS " + key, null, null))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                WorkspaceDto.class
        );
        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/workspaces/" + ws.id() + "/projects")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateProjectRequest(key, "Project " + key, null, null, null, null, null, false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                ProjectDto.class
        );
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
