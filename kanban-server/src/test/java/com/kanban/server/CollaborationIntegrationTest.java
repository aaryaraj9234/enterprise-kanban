package com.kanban.server;

import com.kanban.common.dto.AssignMemberRoleRequest;
import com.kanban.common.dto.AttachmentDto;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CommentDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.UpdateCommentRequest;
import com.kanban.common.dto.UpdateNotificationPreferenceRequest;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class CollaborationIntegrationTest {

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
    void threadedCommentsMentionsAssignmentsAndNotificationPreferencesWork() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse manager = registerUser("collab_pm", "collab_pm@example.com", "StrongPass123!", "Collab PM");
        AuthResponse devA = registerUser("dev_alpha", "alpha@example.com", "StrongPass123!", "Dev Alpha");
        AuthResponse devB = registerUser("dev_beta", "beta@example.com", "StrongPass123!", "Dev Beta");

        String pmBearer = "Bearer " + manager.accessToken();
        String alphaBearer = "Bearer " + devA.accessToken();
        String betaBearer = "Bearer " + devB.accessToken();

        ProjectDto project = createProject(pmBearer, "COL");
        assignMember(pmBearer, project.id(), devA.user().id(), Role.DEVELOPER);
        assignMember(pmBearer, project.id(), devB.user().id(), Role.DEVELOPER);

        BoardDto board = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/boards")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateBoardRequest("Collab Board", null, false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                BoardDto.class
        );

        // Creating task assigned to dev_alpha sends TASK_ASSIGNED notification
        TaskDto task = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/boards/" + board.id() + "/tasks")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateTaskRequest(
                                        null, null, "Review collaboration flow", null, TaskType.STANDARD, TaskPriority.HIGH,
                                        null, null, null, null, null, List.of(devA.user().id()), List.of(), List.of()))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                TaskDto.class
        );

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, alphaBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        // dev_alpha posts comment mentioning @dev_beta -> notifies dev_beta (MENTIONED)
        CommentDto rootComment = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/tasks/" + task.id() + "/comments")
                                .header(HttpHeaders.AUTHORIZATION, alphaBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateCommentRequest(null, "Hey @dev_beta please check this!"))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                CommentDto.class
        );

        mockMvc.perform(get("/api/v1/notifications?unreadOnly=true")
                        .header(HttpHeaders.AUTHORIZATION, betaBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("MENTIONED"));

        // dev_beta disables onMention preference -> subsequent @dev_beta mention is suppressed
        mockMvc.perform(put("/api/v1/notifications/preferences")
                        .header(HttpHeaders.AUTHORIZATION, betaBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateNotificationPreferenceRequest(true, true, false, true, true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onMention").value(false));

        // dev_beta replies to rootComment -> notifies dev_alpha (TASK_COMMENTED)
        CommentDto reply = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/tasks/" + task.id() + "/comments")
                                .header(HttpHeaders.AUTHORIZATION, betaBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CreateCommentRequest(rootComment.id(), "Looks good, @dev_beta self-mention ignored"))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                CommentDto.class
        );
        assertEquals(rootComment.id(), reply.parentCommentId());

        // Mark all read for dev_alpha clears unreadCount to 0
        mockMvc.perform(post("/api/v1/notifications/read-all")
                        .header(HttpHeaders.AUTHORIZATION, alphaBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.markedRead").value(2));

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, alphaBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        // dev_beta cannot edit dev_alpha's comment (403 Forbidden)
        mockMvc.perform(put("/api/v1/comments/" + rootComment.id())
                        .header(HttpHeaders.AUTHORIZATION, betaBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateCommentRequest("Hijacked", rootComment.version()))))
                .andExpect(status().isForbidden());

        // dev_alpha edits and then soft-deletes own comment
        CommentDto edited = objectMapper.readValue(
                mockMvc.perform(put("/api/v1/comments/" + rootComment.id())
                                .header(HttpHeaders.AUTHORIZATION, alphaBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new UpdateCommentRequest("Edited text", rootComment.version()))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.edited").value(true))
                        .andReturn().getResponse().getContentAsString(),
                CommentDto.class
        );

        mockMvc.perform(delete("/api/v1/comments/" + edited.id())
                        .header(HttpHeaders.AUTHORIZATION, alphaBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true))
                .andExpect(jsonPath("$.body").value("[deleted]"));
    }

    @Test
    void attachmentVaultValidatesSignaturesComputesSha256AndServesDownloads() throws Exception {
        registerUser("seed_admin", "seed@example.com", "StrongPass123!", "Seed Admin");
        AuthResponse manager = registerUser("att_pm", "att_pm@example.com", "StrongPass123!", "Att PM");
        AuthResponse dev = registerUser("att_dev", "att_dev@example.com", "StrongPass123!", "Att Dev");
        String pmBearer = "Bearer " + manager.accessToken();
        String devBearer = "Bearer " + dev.accessToken();

        ProjectDto project = createProject(pmBearer, "ATT");
        assignMember(pmBearer, project.id(), dev.user().id(), Role.DEVELOPER);

        BoardDto board = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/projects/" + project.id() + "/boards")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateBoardRequest("Att Board", null, false))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                BoardDto.class
        );

        TaskDto task = objectMapper.readValue(
                mockMvc.perform(post("/api/v1/boards/" + board.id() + "/tasks")
                                .header(HttpHeaders.AUTHORIZATION, pmBearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateTaskRequest(
                                        null, null, "Upload specs", null, TaskType.STANDARD, TaskPriority.MEDIUM,
                                        null, null, null, null, null, null, null, null))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(),
                TaskDto.class
        );

        // Reject disallowed extension
        MockMultipartFile exeFile = new MockMultipartFile(
                "file", "payload.exe", MediaType.APPLICATION_OCTET_STREAM_VALUE, "MZfake".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/tasks/" + task.id() + "/attachments")
                        .file(exeFile)
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isBadRequest());

        // Reject spoofed PDF signature
        MockMultipartFile spoofedPdf = new MockMultipartFile(
                "file", "fake.pdf", MediaType.APPLICATION_PDF_VALUE, "not-a-pdf".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/tasks/" + task.id() + "/attachments")
                        .file(spoofedPdf)
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isBadRequest());

        // Upload valid PDF
        byte[] validPdfBytes = "%PDF-1.7\n%Kanban Spec\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile validPdf = new MockMultipartFile(
                "file", "architecture.pdf", MediaType.APPLICATION_PDF_VALUE, validPdfBytes);
        AttachmentDto uploaded = objectMapper.readValue(
                mockMvc.perform(multipart("/api/v1/tasks/" + task.id() + "/attachments")
                                .file(validPdf)
                                .header(HttpHeaders.AUTHORIZATION, pmBearer))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.originalFilename").value("architecture.pdf"))
                        .andReturn().getResponse().getContentAsString(),
                AttachmentDto.class
        );
        assertTrue(uploaded.sha256Hash() != null && uploaded.sha256Hash().length() == 64);

        // Download returns exact bytes with Content-Disposition attachment
        MvcResult dl = mockMvc.perform(get("/api/v1/attachments/" + uploaded.id() + "/download")
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("architecture.pdf")))
                .andReturn();
        assertArrayEquals(validPdfBytes, dl.getResponse().getContentAsByteArray());

        // Non-uploader developer cannot delete manager's attachment
        mockMvc.perform(delete("/api/v1/attachments/" + uploaded.id())
                        .header(HttpHeaders.AUTHORIZATION, devBearer))
                .andExpect(status().isForbidden());

        // Uploader deletes attachment
        mockMvc.perform(delete("/api/v1/attachments/" + uploaded.id())
                        .header(HttpHeaders.AUTHORIZATION, pmBearer))
                .andExpect(status().isNoContent());
    }

    private void assignMember(String bearer, Long projectId, Long userId, Role role) throws Exception {
        mockMvc.perform(put("/api/v1/projects/" + projectId + "/members")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssignMemberRoleRequest(userId, role))))
                .andExpect(status().isOk());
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
