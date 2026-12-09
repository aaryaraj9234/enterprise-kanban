package com.kanban.server;

import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.AutomationRuleDto;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateAutomationRuleRequest;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateLabelRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateSavedFilterRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.LabelDto;
import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.PagedTaskResponse;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.SavedFilterDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.AutomationTriggerType;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
class ProductivityAndAutomationIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestDatabaseCleaner databaseCleaner;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        databaseCleaner.clean();
    }

    @Test
    void timeTrackingAutomationCycleGuardAndDynamicSearchWorkEndToEnd() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse manager = registerUser("prod_pm", "prod_pm@example.com", "StrongPass123!", "Prod PM");
        AuthResponse dev = registerUser("prod_dev", "prod_dev@example.com", "StrongPass123!", "Prod Dev");
        String pmBearer = "Bearer " + manager.accessToken();
        String devBearer = "Bearer " + dev.accessToken();

        ProjectDto project = createProject(pmBearer, "OPS");
        mockMvc.perform(put("/api/v1/projects/" + project.id() + "/members")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssignMemberRoleRequest(dev.user().id(), Role.DEVELOPER))))
                .andExpect(status().isOk());

        BoardDto board = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/boards")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateBoardRequest("Ops Board", null, false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                BoardDto.class
        );
        BoardColumnDto backlogCol = board.columns().get(0);
        BoardColumnDto todoCol = board.columns().get(1);

        LabelDto urgentLabel = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/labels")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateLabelRequest("Urgent", "#EF4444"))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                LabelDto.class
        );

        // Rule A: When moved to TO_DO -> setPriority=HIGH and notifyMessage
        AutomationRuleDto ruleA = createRule(pmBearer, project.id(), "Escalate To Do",
                AutomationTriggerType.TASK_MOVED, "{\"statusCode\":\"TO_DO\"}",
                "{\"setPriority\":\"HIGH\",\"notifyMessage\":\"Task entered To Do\"}");

        // Rule B: When priority changes to HIGH -> setPriority=CRITICAL + add Urgent label
        AutomationRuleDto ruleB = createRule(pmBearer, project.id(), "Tag Critical",
                AutomationTriggerType.PRIORITY_CHANGED, "{\"priority\":\"HIGH\"}",
                "{\"setPriority\":\"CRITICAL\",\"addLabelId\":" + urgentLabel.id() + "}");

        // Rule C: Cycle back to HIGH when CRITICAL -> must NOT infinite-loop (Rule B skipped on re-entry)
        createRule(pmBearer, project.id(), "Bounce Cycle",
                AutomationTriggerType.PRIORITY_CHANGED, "{\"priority\":\"CRITICAL\"}",
                "{\"setPriority\":\"HIGH\"}");

        TaskDto t1 = createTask(pmBearer, board.id(), backlogCol.id(), "Fix production latency",
                TaskPriority.LOW, List.of(dev.user().id()));
        TaskDto t2 = createTask(pmBearer, board.id(), backlogCol.id(), "Update docs",
                TaskPriority.LOW, List.of());

        // Move t1 -> TO_DO triggers Rule A -> Rule B -> Rule C -> Rule B skipped by cycle guard!
        mockMvc.perform(post("/api/v1/tasks/" + t1.id() + "/move")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MoveTaskRequest(todoCol.id(), 0, t1.version()))))
                .andExpect(status().isOk());

        // Rule A succeeded and Rule B recorded both SUCCESS and SKIPPED (cycle guard)
        mockMvc.perform(get("/api/v1/automations/" + ruleA.id() + "/executions")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("SUCCESS"));

        mockMvc.perform(get("/api/v1/automations/" + ruleB.id() + "/executions")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].status", hasItem("SKIPPED")));

        // Automation added Urgent label to t1
        TaskDto afterAuto = objectMapper.readValue(
                mockMvc.perform(get("/api/v1/tasks/" + t1.id())
                                .header(HttpHeaders.AUTHORIZATION, devBearer))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(),
                TaskDto.class
        );
        assertEquals(1, afterAuto.labels().size());

        // Time tracking: start/stop timer + manual 90m log
        mockMvc.perform(post("/api/v1/tasks/" + t1.id() + "/timer/start")
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.running").value(true));

        // Second timer rejected while running
        mockMvc.perform(post("/api/v1/tasks/" + t2.id() + "/timer/start")
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/tasks/" + t1.id() + "/timer/stop")
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(false));

        mockMvc.perform(post("/api/v1/tasks/" + t1.id() + "/time-entries")
                        .header(HttpHeaders.AUTHORIZATION, devBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ManualTimeEntryRequest(Instant.now().minus(2, ChronoUnit.HOURS), 90, "Profiling"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.durationMinutes").value(90));

        TaskDto withTime = objectMapper.readValue(
                mockMvc.perform(get("/api/v1/tasks/" + t1.id())
                                .header(HttpHeaders.AUTHORIZATION, devBearer))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(),
                TaskDto.class
        );
        assertTrue(withTime.actualHours().compareTo(new BigDecimal("1.50")) >= 0);

        mockMvc.perform(get("/api/v1/timesheets/me")
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // Dynamic search with query + label filter + pagination
        MvcResult searchRes = mockMvc.perform(get("/api/v1/projects/" + project.id()
                        + "/tasks/search?query=latency&labelId=" + urgentLabel.id() + "&page=0&size=10")
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isOk())
                .andReturn();
        PagedTaskResponse paged = objectMapper.readValue(searchRes.getResponse().getContentAsString(), PagedTaskResponse.class);
        assertEquals(1, paged.totalElements());
        assertEquals("OPS-1", paged.content().get(0).taskKey());

        // Saved filters ownership enforcement
        SavedFilterDto filter = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/filters")
                                .header(HttpHeaders.AUTHORIZATION, devBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateSavedFilterRequest(project.id(), "My Urgent Bugs", "{\"priority\":\"HIGH\"}"))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                SavedFilterDto.class
        );

        mockMvc.perform(delete("/api/v1/filters/" + filter.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/filters/" + filter.id())
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isNoContent());
    }

    private AutomationRuleDto createRule(
            String bearer,
            Long projectId,
            String name,
            AutomationTriggerType trigger,
            String conditionsJson,
            String actionsJson
    ) throws Exception {
        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + projectId + "/automations")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateAutomationRuleRequest(
                                        name, trigger, null, conditionsJson, actionsJson, true))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                AutomationRuleDto.class
        );
    }

    private TaskDto createTask(
            String bearer,
            Long boardId,
            Long colId,
            String title,
            TaskPriority priority,
            List<Long> assignees
    ) throws Exception {
        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/boards/" + boardId + "/tasks")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateTaskRequest(
                                        colId, null, title, null, TaskType.STANDARD, priority,
                                        null, null, null, null, null, assignees, null, null))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                TaskDto.class
        );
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
