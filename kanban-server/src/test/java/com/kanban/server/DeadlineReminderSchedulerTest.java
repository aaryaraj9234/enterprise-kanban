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
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import com.kanban.server.service.DeadlineReminderScheduler;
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
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class DeadlineReminderSchedulerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DeadlineReminderScheduler scheduler;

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
    void dispatchesOverdueAndApproachingAlertsOncePerWindow() throws Exception {
        AuthResponse user = registerUser("sched_user", "sched@example.com", "StrongPass123!", "Sched User");
        String bearer = "Bearer " + user.accessToken();

        OrganizationDto org = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/organizations")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateOrganizationRequest("Sched Org", null, null))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                OrganizationDto.class
        );
        WorkspaceDto ws = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/organizations/" + org.id() + "/workspaces")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateWorkspaceRequest("Sched WS", null, null))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                WorkspaceDto.class
        );
        ProjectDto project = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/workspaces/" + ws.id() + "/projects")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateProjectRequest("SCH", "Sched Project", null, null, null, null, null, false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                ProjectDto.class
        );
        BoardDto board = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/boards")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateBoardRequest("Sched Board", null, false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                BoardDto.class
        );

        createTask(bearer, board.id(), "Overdue item", LocalDate.now().minusDays(1), user.user().id());
        createTask(bearer, board.id(), "Due tomorrow item", LocalDate.now().plusDays(1), user.user().id());

        int firstRun = scheduler.dispatchDeadlineAndOverdueReminders();
        assertEquals(2, firstRun);

        // Deduplication suppresses duplicate alerts on immediate re-run
        int secondRun = scheduler.dispatchDeadlineAndOverdueReminders();
        assertEquals(0, secondRun);

        mockMvc.perform(get("/api/v1/notifications?unreadOnly=true")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    private void createTask(String bearer, Long boardId, String title, LocalDate dueDate, Long assigneeId) throws Exception {
        mockMvc.perform(post("/api/v1/boards/" + boardId + "/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTaskRequest(
                                null, null, title, null, TaskType.STANDARD, TaskPriority.HIGH,
                                null, dueDate, null, null, null, List.of(assigneeId), null, null))))
                .andExpect(status().isCreated());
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
