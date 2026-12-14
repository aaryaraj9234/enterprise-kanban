package com.kanban.server;

import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import com.kanban.server.service.RecurringTaskScheduler;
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
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class RecurringTaskSchedulerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RecurringTaskScheduler scheduler;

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
    void validatesCronAndSpawnsDueRecurringOccurrenceOnce() throws Exception {
        AuthResponse auth = postJson("/api/v1/auth/register", null,
                new RegisterRequest("rec_user", "rec_user@example.com", "StrongPass123!", "Rec User"),
                AuthResponse.class, 201);
        String token = auth.accessToken();

        OrganizationDto org = postJson("/api/v1/organizations", token,
                new CreateOrganizationRequest("Rec Org", null, null), OrganizationDto.class, 201);
        WorkspaceDto ws = postJson("/api/v1/organizations/" + org.id() + "/workspaces", token,
                new CreateWorkspaceRequest("Rec WS", null, null), WorkspaceDto.class, 201);
        ProjectDto project = postJson("/api/v1/workspaces/" + ws.id() + "/projects", token,
                new CreateProjectRequest("REC", "Rec Project", null, null, null, null, null, false),
                ProjectDto.class, 201);
        BoardDto board = postJson("/api/v1/projects/" + project.id() + "/boards", token,
                new CreateBoardRequest("Rec Board", null, false), BoardDto.class, 201);

        // Invalid cron is rejected with HTTP 400
        mockMvc.perform(post("/api/v1/boards/" + board.id() + "/tasks")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTaskRequest(
                                null, null, "Bad Cron Task", null, TaskType.STANDARD, TaskPriority.MEDIUM,
                                null, null, null, "invalid-cron", null, null, null, null))))
                .andExpect(status().isBadRequest());

        // Valid cron (every minute) is accepted
        postJson("/api/v1/boards/" + board.id() + "/tasks", token,
                new CreateTaskRequest(
                        null, null, "Weekly Standup Prep", "Checklist template",
                        TaskType.STANDARD, TaskPriority.HIGH, null, null, null,
                        "0 * * * * *", null, List.of(auth.user().id()), null, null),
                TaskDto.class, 201);

        // Evaluate 65 seconds ahead: spawns 1 occurrence
        int firstRun = scheduler.processRecurringTasksAt(Instant.now().plusSeconds(65));
        assertEquals(1, firstRun);

        // Second evaluation at current instant: activity log dedupe prevents duplicate spawn
        int secondRun = scheduler.processRecurringTasksAt(Instant.now());
        assertEquals(0, secondRun);

        MvcResult listRes = mockMvc.perform(get("/api/v1/boards/" + board.id() + "/tasks")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        List<TaskDto> tasks = objectMapper.readValue(
                listRes.getResponse().getContentAsString(), new TypeReference<>() {});
        assertEquals(2, tasks.size());
    }

    private <T> T postJson(String url, String token, Object body, Class<T> responseType, int expectedStatus)
            throws Exception {
        var req = post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
        if (token != null) {
            req.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        MvcResult result = mockMvc.perform(req)
                .andExpect(status().is(expectedStatus))
                .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), responseType);
    }
}
