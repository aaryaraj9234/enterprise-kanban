package com.kanban.server;

import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.BulkTaskActionRequest;
import com.kanban.common.dto.ChecklistDto;
import com.kanban.common.dto.ChecklistItemDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateChecklistItemRequest;
import com.kanban.common.dto.CreateChecklistRequest;
import com.kanban.common.dto.CreateLabelRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateSubtaskRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.LabelDto;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.SubtaskDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.UpdateBoardColumnRequest;
import com.kanban.common.dto.UpdateSubtaskRequest;
import com.kanban.common.dto.UpdateTaskRequest;
import com.kanban.common.dto.WorkspaceDto;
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
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class TaskIntegrationTest {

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
    void taskLifecycleWorkflowMovesWipLimitSubtasksChecklistsAndBulkActions() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse manager = registerUser("task_pm", "task_pm@example.com", "StrongPass123!", "Task PM");
        AuthResponse viewer = registerUser("task_viewer", "task_viewer@example.com", "StrongPass123!", "Task Viewer");
        String pmBearer = "Bearer " + manager.accessToken();

        ProjectDto project = createProject(pmBearer, "KAN");
        mockMvc.perform(put("/api/v1/projects/" + project.id() + "/members")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssignMemberRoleRequest(viewer.user().id(), Role.VIEWER))))
                .andExpect(status().isOk());

        BoardDto board = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/boards")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateBoardRequest("Core Board", null, false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                BoardDto.class
        );
        BoardColumnDto backlogCol = board.columns().get(0);
        BoardColumnDto todoCol = board.columns().get(1);
        BoardColumnDto doneCol = board.columns().get(5);

        // Set WIP limit = 1 on To Do column
        mockMvc.perform(put("/api/v1/boards/" + board.id() + "/columns/" + todoCol.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateBoardColumnRequest("To Do", 1, todoCol.version()))))
                .andExpect(status().isOk());

        // Create project label
        LabelDto backendLabel = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/labels")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateLabelRequest("Backend", "#8B5CF6"))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                LabelDto.class
        );

        // Viewer cannot create tasks
        mockMvc.perform(post("/api/v1/boards/" + board.id() + "/tasks")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTaskRequest(
                                null, null, "Blocked Task", null, null, null, null, null, null, null, null, null, null, null))))
                .andExpect(status().isForbidden());

        // Create two tasks in Backlog
        TaskDto t1 = createTask(pmBearer, board.id(), backlogCol.id(), "Implement Task API", TaskPriority.HIGH, List.of(backendLabel.id()), List.of(manager.user().id()));
        TaskDto t2 = createTask(pmBearer, board.id(), backlogCol.id(), "Implement Drag Drop", TaskPriority.MEDIUM, List.of(), List.of());
        assertEquals("KAN-1", t1.taskKey());
        assertEquals("KAN-2", t2.taskKey());

        // Board task counter reflects 2 tasks in Backlog
        mockMvc.perform(get("/api/v1/boards/" + board.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[0].taskCount").value(2));

        // Disallowed workflow jump (BACKLOG -> DONE) fails
        mockMvc.perform(post("/api/v1/tasks/" + t1.id() + "/move")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MoveTaskRequest(doneCol.id(), 0, t1.version()))))
                .andExpect(status().isBadRequest());

        // Valid move BACKLOG -> TO_DO succeeds
        TaskDto moved1 = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/tasks/" + t1.id() + "/move")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new MoveTaskRequest(todoCol.id(), 0, t1.version()))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.statusCode").value("TO_DO"))
                        .andReturn().getResponse().getContentAsString(),
                TaskDto.class
        );

        // Moving second task into TO_DO hits WIP limit = 1 -> 409 Conflict
        mockMvc.perform(post("/api/v1/tasks/" + t2.id() + "/move")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MoveTaskRequest(todoCol.id(), 0, t2.version()))))
                .andExpect(status().isConflict());

        // Stale version on update fails with 409 Conflict
        mockMvc.perform(put("/api/v1/tasks/" + moved1.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTaskRequest(
                                "Stale Title", null, TaskType.STANDARD, TaskPriority.CRITICAL,
                                null, null, null, null, null, null, null, null, t1.version()))))
                .andExpect(status().isConflict());

        // Add 1 subtask (completed) + 1 checklist item (not completed) => 50% completion
        SubtaskDto sub = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/tasks/" + moved1.id() + "/subtasks")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateSubtaskRequest("Write repository", manager.user().id(), LocalDate.now().plusDays(2)))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                SubtaskDto.class
        );
        mockMvc.perform(put("/api/v1/tasks/" + moved1.id() + "/subtasks/" + sub.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateSubtaskRequest("Write repository", manager.user().id(), sub.dueDate(), true, sub.version()))))
                .andExpect(status().isOk());

        ChecklistDto checklist = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/tasks/" + moved1.id() + "/checklists")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateChecklistRequest("Definition of Done"))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                ChecklistDto.class
        );
        ChecklistItemDto item = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/tasks/" + moved1.id() + "/checklists/" + checklist.id() + "/items")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateChecklistItemRequest("Peer review"))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                ChecklistItemDto.class
        );

        mockMvc.perform(get("/api/v1/tasks/" + moved1.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtaskCount").value(1))
                .andExpect(jsonPath("$.completedSubtaskCount").value(1))
                .andExpect(jsonPath("$.checklistItemCount").value(1))
                .andExpect(jsonPath("$.completedChecklistItemCount").value(0))
                .andExpect(jsonPath("$.completionPercent").value(50));

        // Toggle checklist item completed => 100% completion
        mockMvc.perform(post("/api/v1/tasks/" + moved1.id() + "/checklists/" + checklist.id() + "/items/" + item.id() + "/toggle?completed=true")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true));

        mockMvc.perform(get("/api/v1/tasks/" + moved1.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completionPercent").value(100));

        // Bulk priority update & archive
        mockMvc.perform(post("/api/v1/projects/" + project.id() + "/tasks/bulk")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BulkTaskActionRequest(
                                List.of(moved1.id(), t2.id()), BulkTaskActionRequest.Action.SET_PRIORITY, TaskPriority.CRITICAL, null, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].priority").value("CRITICAL"));

        mockMvc.perform(post("/api/v1/tasks/" + t2.id() + "/duplicate")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.taskKey").value("KAN-3"));
    }

    private TaskDto createTask(
            String bearer,
            Long boardId,
            Long columnId,
            String title,
            TaskPriority priority,
            List<Long> labelIds,
            List<Long> assigneeIds
    ) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/boards/" + boardId + "/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTaskRequest(
                                columnId, null, title, "Task details", TaskType.STANDARD, priority,
                                LocalDate.now(), LocalDate.now().plusDays(5), BigDecimal.valueOf(4.5),
                                null, null, assigneeIds, List.of(), labelIds))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readValue(res.getResponse().getContentAsString(), TaskDto.class);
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
