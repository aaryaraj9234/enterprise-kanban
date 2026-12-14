package com.kanban.server;

import com.kanban.common.dto.AnalyticsOverviewDto;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.SyncOperationDto;
import com.kanban.common.dto.SyncResultDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.UpdateTaskRequest;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.SyncOperationType;
import com.kanban.common.enums.SyncStatus;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AnalyticsExportAndSyncIntegrationTest {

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
    void analyticsCsvPdfExportsAndOfflineSyncWithConflictDetectionWork() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse manager = registerUser("rep_pm", "rep_pm@example.com", "StrongPass123!", "Report PM");
        String bearer = "Bearer " + manager.accessToken();

        ProjectDto project = createProject(bearer, "REP");
        BoardDto board = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/boards")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateBoardRequest("Analytics Board", null, false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                BoardDto.class
        );
        BoardColumnDto backlog = board.columns().get(0);
        BoardColumnDto todo = board.columns().get(1);
        BoardColumnDto inProgress = board.columns().get(2);
        BoardColumnDto review = board.columns().get(3);
        BoardColumnDto testing = board.columns().get(4);
        BoardColumnDto done = board.columns().get(5);

        // Overdue task
        TaskDto overdueTask = createTask(bearer, board.id(), backlog.id(), "Overdue task",
                TaskPriority.HIGH, LocalDate.now().minusDays(2), BigDecimal.valueOf(5), List.of(manager.user().id()));

        // Completed task (walk through workflow to DONE)
        TaskDto completedTask = createTask(bearer, board.id(), backlog.id(), "Done task",
                TaskPriority.MEDIUM, LocalDate.now().plusDays(2), BigDecimal.valueOf(3), List.of());
        completedTask = move(bearer, completedTask.id(), todo.id());
        completedTask = move(bearer, completedTask.id(), inProgress.id());
        completedTask = move(bearer, completedTask.id(), review.id());
        completedTask = move(bearer, completedTask.id(), testing.id());
        move(bearer, completedTask.id(), done.id());

        // Analytics verification
        AnalyticsOverviewDto overview = objectMapper.readValue(
                mockMvc.perform(get("/api/v1/projects/" + project.id() + "/analytics")
                                .header(HttpHeaders.AUTHORIZATION, bearer))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(),
                AnalyticsOverviewDto.class
        );
        assertEquals(2L, overview.totalTasks());
        assertEquals(1L, overview.completedTasks());
        assertEquals(1L, overview.overdueTasks());
        assertEquals(50.0, overview.completionRatePercent());
        assertEquals(1L, overview.workloadByMember().get("rep_pm"));

        // CSV Export verification
        byte[] csvBytes = mockMvc.perform(get("/api/v1/projects/" + project.id() + "/export/csv")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        String csv = new String(csvBytes, StandardCharsets.UTF_8);
        assertTrue(csv.contains("Task Key,Title,Status,Priority"));
        assertTrue(csv.contains("REP-1"));
        assertTrue(csv.contains("Overdue task"));

        // PDF Export verification
        byte[] pdfBytes = mockMvc.perform(get("/api/v1/projects/" + project.id() + "/export/pdf")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertTrue(pdfBytes.length > 100);
        assertEquals('%', (char) pdfBytes[0]);
        assertEquals('P', (char) pdfBytes[1]);
        assertEquals('D', (char) pdfBytes[2]);
        assertEquals('F', (char) pdfBytes[3]);

        // Offline Sync Replay: valid update + valid comment + stale-version conflict
        String validUpdatePayload = objectMapper.writeValueAsString(new UpdateTaskRequest(
                "Updated offline title", null, TaskType.STANDARD, TaskPriority.CRITICAL,
                null, LocalDate.now().plusDays(1), null, null, null, null, null, null, null));
        String commentPayload = objectMapper.writeValueAsString(new CreateCommentRequest(null, "Offline comment"));
        String staleUpdatePayload = objectMapper.writeValueAsString(new UpdateTaskRequest(
                "Stale edit", null, TaskType.STANDARD, TaskPriority.LOW,
                null, null, null, null, null, null, null, null, null));

        List<SyncOperationDto> batch = List.of(
                new SyncOperationDto("op-1", SyncOperationType.UPDATE_TASK, overdueTask.id(), overdueTask.version(), validUpdatePayload),
                new SyncOperationDto("op-2", SyncOperationType.ADD_COMMENT, overdueTask.id(), null, commentPayload),
                new SyncOperationDto("op-3", SyncOperationType.UPDATE_TASK, overdueTask.id(), overdueTask.version(), staleUpdatePayload)
        );

        MvcResult syncRes = mockMvc.perform(post("/api/v1/sync/operations")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(batch)))
                .andExpect(status().isOk())
                .andReturn();
        List<SyncResultDto> results = objectMapper.readValue(
                syncRes.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );
        assertEquals(3, results.size());
        assertEquals(SyncStatus.SYNCED, results.get(0).status());
        assertEquals(SyncStatus.SYNCED, results.get(1).status());
        assertEquals(SyncStatus.CONFLICT, results.get(2).status());
        assertEquals(results.get(0).currentVersion(), results.get(2).currentVersion());

        // CSV Import creates tasks from uploaded file
        String importCsvData = "Title,Description,Priority,Due Date,Estimated Hours\n"
                + "Imported Alpha,From CSV,HIGH," + LocalDate.now().plusDays(5) + ",4.5\n"
                + "Imported Beta,Second row,LOW,,1.0\n";
        MockMultipartFile csvMultipart = new MockMultipartFile(
                "file", "import.csv", "text/csv", importCsvData.getBytes(StandardCharsets.UTF_8));
        MvcResult importRes = mockMvc.perform(multipart("/api/v1/projects/" + project.id()
                        + "/boards/" + board.id() + "/import/csv")
                        .file(csvMultipart)
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isCreated())
                .andReturn();
        List<TaskDto> importedTasks = objectMapper.readValue(
                importRes.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );
        assertEquals(2, importedTasks.size());
        assertEquals("Imported Alpha", importedTasks.get(0).title());
        assertEquals(TaskPriority.HIGH, importedTasks.get(0).priority());

        MvcResult jsonRes = mockMvc.perform(get("/api/v1/projects/" + project.id() + "/export/json")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andReturn();
        String jsonBody = jsonRes.getResponse().getContentAsString();
        java.util.Map<String, Object> snapshot = objectMapper.readValue(jsonBody, new TypeReference<>() {});
        java.util.Map<?, ?> projectSnapshot = (java.util.Map<?, ?>) snapshot.get("project");
        assertEquals(project.projectKey(), projectSnapshot.get("projectKey"));
        assertTrue(jsonBody.contains("Imported Alpha"));

        MockMultipartFile backupFile = new MockMultipartFile(
                "file",
                "rep-backup.json",
                MediaType.APPLICATION_JSON_VALUE,
                jsonRes.getResponse().getContentAsByteArray()
        );
        MvcResult restoreRes = mockMvc.perform(multipart("/api/v1/workspaces/" + project.workspaceId()
                        + "/projects/import/json?projectKey=RST&projectName=Restored+Project")
                        .file(backupFile)
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isCreated())
                .andReturn();
        ProjectDto restored = objectMapper.readValue(restoreRes.getResponse().getContentAsString(), ProjectDto.class);
        assertEquals("RST", restored.projectKey());

        MvcResult restoredSearch = mockMvc.perform(get("/api/v1/projects/" + restored.id() + "/tasks/search?query=Imported")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andReturn();
        assertTrue(restoredSearch.getResponse().getContentAsString().contains("Imported Alpha"));
    }

    private TaskDto move(String bearer, Long taskId, Long targetColId) throws Exception {
        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/tasks/" + taskId + "/move")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new MoveTaskRequest(targetColId, 0, null))))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(),
                TaskDto.class
        );
    }

    private TaskDto createTask(
            String bearer,
            Long boardId,
            Long colId,
            String title,
            TaskPriority priority,
            LocalDate dueDate,
            BigDecimal estimatedHours,
            List<Long> assignees
    ) throws Exception {
        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/boards/" + boardId + "/tasks")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateTaskRequest(
                                        colId, null, title, null, TaskType.STANDARD, priority,
                                        null, dueDate, estimatedHours, null, null, assignees, null, null))))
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
