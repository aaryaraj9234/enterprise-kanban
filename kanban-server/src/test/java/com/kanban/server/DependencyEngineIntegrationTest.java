package com.kanban.server;

import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateDependencyRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.CreateWorkflowRequest;
import com.kanban.common.dto.CreateWorkflowStatusRequest;
import com.kanban.common.dto.CreateWorkflowTransitionRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.DependencyOverrideRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.WorkflowDto;
import com.kanban.common.dto.WorkflowStatusDto;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.DependencyType;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import com.kanban.common.enums.WorkflowStatusCategory;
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

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class DependencyEngineIntegrationTest {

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
    void dfsRejectsCyclesAndEnforcesFinishToStartBlockingWithManagerOverride() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse manager = registerUser("dep_pm", "dep_pm@example.com", "StrongPass123!", "Dep PM");
        AuthResponse dev = registerUser("dep_dev", "dep_dev@example.com", "StrongPass123!", "Dep Dev");
        String pmBearer = "Bearer " + manager.accessToken();
        String devBearer = "Bearer " + dev.accessToken();

        ProjectDto project = createProject(pmBearer, "DEP");
        mockMvc.perform(put("/api/v1/projects/" + project.id() + "/members")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssignMemberRoleRequest(dev.user().id(), Role.DEVELOPER))))
                .andExpect(status().isOk());

        BoardDto board = createSimpleBoard(pmBearer, project.id());
        BoardColumnDto todoCol = board.columns().get(0);
        BoardColumnDto inProgressCol = board.columns().get(1);
        BoardColumnDto doneCol = board.columns().get(2);

        TaskDto taskA = createTask(pmBearer, board.id(), todoCol.id(), "Task A");
        TaskDto taskB = createTask(pmBearer, board.id(), todoCol.id(), "Task B");
        TaskDto taskC = createTask(pmBearer, board.id(), todoCol.id(), "Task C");

        // Self-dependency rejected
        mockMvc.perform(post("/api/v1/dependencies")
                        .header(HttpHeaders.AUTHORIZATION, devBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateDependencyRequest(taskA.id(), taskA.id(), DependencyType.FINISH_TO_START))))
                .andExpect(status().isBadRequest());

        // A -> B -> C succeeds
        TaskDependencyDto depAB = createDependency(devBearer, taskA.id(), taskB.id(), DependencyType.FINISH_TO_START);
        createDependency(devBearer, taskB.id(), taskC.id(), DependencyType.FINISH_TO_START);

        // C -> A creates a 3-node cycle -> 409 Conflict
        mockMvc.perform(post("/api/v1/dependencies")
                        .header(HttpHeaders.AUTHORIZATION, devBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateDependencyRequest(taskC.id(), taskA.id(), DependencyType.FINISH_TO_START))))
                .andExpect(status().isConflict());

        // Task B reports blocked == true
        TaskDto fetchedB = getTask(devBearer, taskB.id());
        assertTrue(fetchedB.blocked());

        // Moving B into IN_PROGRESS fails while A is unfinished
        mockMvc.perform(post("/api/v1/tasks/" + taskB.id() + "/move")
                        .header(HttpHeaders.AUTHORIZATION, devBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MoveTaskRequest(inProgressCol.id(), 0, fetchedB.version()))))
                .andExpect(status().isConflict());

        // Developer cannot record an override (403 Forbidden)
        mockMvc.perform(post("/api/v1/dependencies/" + depAB.id() + "/override")
                        .header(HttpHeaders.AUTHORIZATION, devBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DependencyOverrideRequest("Need parallel work"))))
                .andExpect(status().isForbidden());

        // Project Manager records override -> B becomes unblocked and can move to IN_PROGRESS and DONE
        mockMvc.perform(post("/api/v1/dependencies/" + depAB.id() + "/override")
                        .header(HttpHeaders.AUTHORIZATION, pmBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DependencyOverrideRequest("Approved parallel hotfix"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentlyBlocking").value(false))
                .andExpect(jsonPath("$.overrideReason").value("Approved parallel hotfix"));

        TaskDto unblockedB = getTask(devBearer, taskB.id());
        assertFalse(unblockedB.blocked());

        TaskDto inProgB = moveTask(devBearer, taskB.id(), inProgressCol.id(), unblockedB.version());
        moveTask(devBearer, taskB.id(), doneCol.id(), inProgB.version());

        // Task B now has 2 dependencies (A->B and B->C)
        mockMvc.perform(get("/api/v1/tasks/" + taskB.id() + "/dependencies")
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void startToStartAndFinishToFinishRulesEnforcePredecessorProgress() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse manager = registerUser("dep2_pm", "dep2_pm@example.com", "StrongPass123!", "Dep2 PM");
        String bearer = "Bearer " + manager.accessToken();

        ProjectDto project = createProject(bearer, "SSFF");
        BoardDto board = createSimpleBoard(bearer, project.id());
        BoardColumnDto todoCol = board.columns().get(0);
        BoardColumnDto inProgressCol = board.columns().get(1);
        BoardColumnDto doneCol = board.columns().get(2);

        TaskDto pred = createTask(bearer, board.id(), todoCol.id(), "Predecessor");
        TaskDto ssSucc = createTask(bearer, board.id(), todoCol.id(), "SS Successor");
        TaskDto ffSucc = createTask(bearer, board.id(), todoCol.id(), "FF Successor");

        createDependency(bearer, pred.id(), ssSucc.id(), DependencyType.START_TO_START);
        createDependency(bearer, pred.id(), ffSucc.id(), DependencyType.FINISH_TO_FINISH);

        // FF Successor CAN start before Predecessor finishes, but CANNOT finish before Predecessor finishes
        TaskDto ffInProgress = moveTask(bearer, ffSucc.id(), inProgressCol.id(), ffSucc.version());
        mockMvc.perform(post("/api/v1/tasks/" + ffSucc.id() + "/move")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MoveTaskRequest(doneCol.id(), 0, ffInProgress.version()))))
                .andExpect(status().isConflict());

        // SS Successor CANNOT start while Predecessor is still in TODO
        mockMvc.perform(post("/api/v1/tasks/" + ssSucc.id() + "/move")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MoveTaskRequest(inProgressCol.id(), 0, ssSucc.version()))))
                .andExpect(status().isConflict());

        // Once Predecessor moves to IN_PROGRESS, SS Successor unblocks and can start
        TaskDto predStarted = moveTask(bearer, pred.id(), inProgressCol.id(), pred.version());
        assertFalse(getTask(bearer, ssSucc.id()).blocked());
        moveTask(bearer, ssSucc.id(), inProgressCol.id(), ssSucc.version());

        // Once Predecessor moves to DONE, FF Successor can finish
        TaskDto latestPred = getTask(bearer, pred.id());
        moveTask(bearer, pred.id(), doneCol.id(), latestPred.version());
        TaskDto latestFf = getTask(bearer, ffSucc.id());
        TaskDto doneFf = moveTask(bearer, ffSucc.id(), doneCol.id(), latestFf.version());
        assertEquals("DONE", doneFf.statusCode());
    }

    private BoardDto createSimpleBoard(String bearer, Long projectId) throws Exception {
        WorkflowDto wf = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + projectId + "/workflows")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateWorkflowRequest("Simple 3-Step", false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                WorkflowDto.class
        );
        WorkflowStatusDto todo = addStatus(bearer, wf.id(), "TODO", "To Do", WorkflowStatusCategory.TODO, 0, false);
        WorkflowStatusDto inProg = addStatus(bearer, wf.id(), "IN_PROGRESS", "In Progress", WorkflowStatusCategory.IN_PROGRESS, 1, false);
        WorkflowStatusDto done = addStatus(bearer, wf.id(), "DONE", "Done", WorkflowStatusCategory.DONE, 2, true);
        addTransition(bearer, wf.id(), todo.id(), inProg.id());
        addTransition(bearer, wf.id(), inProg.id(), done.id());

        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + projectId + "/boards")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateBoardRequest("Dep Board", wf.id(), false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                BoardDto.class
        );
    }

    private WorkflowStatusDto addStatus(
            String bearer,
            Long wfId,
            String code,
            String name,
            WorkflowStatusCategory category,
            int sortOrder,
            boolean terminal
    ) throws Exception {
        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/workflows/" + wfId + "/statuses")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateWorkflowStatusRequest(code, name, category, "#3B82F6", sortOrder, terminal))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                WorkflowStatusDto.class
        );
    }

    private void addTransition(String bearer, Long wfId, Long fromId, Long toId) throws Exception {
        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateWorkflowTransitionRequest(fromId, toId, false, null))))
                .andExpect(status().isCreated());
    }

    private TaskDependencyDto createDependency(
            String bearer,
            Long predId,
            Long succId,
            DependencyType type
    ) throws Exception {
        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/dependencies")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateDependencyRequest(predId, succId, type))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                TaskDependencyDto.class
        );
    }

    private TaskDto createTask(String bearer, Long boardId, Long colId, String title) throws Exception {
        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/boards/" + boardId + "/tasks")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateTaskRequest(
                                        colId, null, title, null, TaskType.STANDARD, TaskPriority.MEDIUM,
                                        null, null, null, null, null, null, null, null))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                TaskDto.class
        );
    }

    private TaskDto getTask(String bearer, Long taskId) throws Exception {
        return objectMapper.readValue(
                mockMvc.perform(get("/api/v1/tasks/" + taskId)
                                .header(HttpHeaders.AUTHORIZATION, bearer))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(),
                TaskDto.class
        );
    }

    private TaskDto moveTask(String bearer, Long taskId, Long targetColId, Long version) throws Exception {
        return objectMapper.readValue(
                mockMvc.perform(post("/api/v1/tasks/" + taskId + "/move")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new MoveTaskRequest(targetColId, 0, version))))
                        .andExpect(status().isOk())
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
