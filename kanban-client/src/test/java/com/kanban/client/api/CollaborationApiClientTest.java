package com.kanban.client.api;

import com.kanban.common.dto.AttachmentDto;
import com.kanban.common.dto.AutomationRuleDto;
import com.kanban.common.dto.CommentDto;
import com.kanban.common.dto.CreateAutomationRuleRequest;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.CreateDependencyRequest;
import com.kanban.common.dto.CreateSubtaskRequest;
import com.kanban.common.dto.DependencyOverrideRequest;
import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.SubtaskDto;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.common.dto.TimeEntryDto;
import com.kanban.common.enums.AutomationTriggerType;
import com.kanban.common.enums.DependencyType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CollaborationApiClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void postsCommentAndDependencyToExpectedEndpoints() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> commentResp = mock(HttpResponse.class);
        HttpResponse<String> depResp = mock(HttpResponse.class);

        CommentDto comment = new CommentDto(
                10L, 5L, null, 2L, "dev", "Dev User", "Looks good @lead", false, false, 0L, Instant.now(), Instant.now()
        );
        TaskDependencyDto dep = new TaskDependencyDto(
                20L, 4L, "KAN-4", "Design API", false, 5L, "KAN-5", "Build Client",
                DependencyType.FINISH_TO_START, true, null, null, null, Instant.now()
        );

        when(commentResp.statusCode()).thenReturn(201);
        when(commentResp.body()).thenReturn(objectMapper.writeValueAsString(comment));
        when(depResp.statusCode()).thenReturn(201);
        when(depResp.body()).thenReturn(objectMapper.writeValueAsString(dep));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(commentResp, depResp);

        CollaborationApiClient client = new CollaborationApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        CommentDto actualComment = client.addComment("jwt", 5L, new CreateCommentRequest(null, "Looks good @lead"));
        TaskDependencyDto actualDep = client.createDependency(
                "jwt", new CreateDependencyRequest(4L, 5L, DependencyType.FINISH_TO_START));

        assertEquals(10L, actualComment.id());
        assertEquals(20L, actualDep.id());
        assertTrue(actualDep.currentlyBlocking());
    }

    @Test
    @SuppressWarnings("unchecked")
    void startsTimerAndLogsManualWork() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> startResp = mock(HttpResponse.class);
        HttpResponse<String> manualResp = mock(HttpResponse.class);

        Instant now = Instant.now();
        TimeEntryDto running = new TimeEntryDto(1L, 5L, "KAN-5", 2L, "dev", now, null, 0, "TIMER", null, true, now);
        TimeEntryDto manual = new TimeEntryDto(2L, 5L, "KAN-5", 2L, "dev", now, now.plusSeconds(3600), 60, "MANUAL", "Pairing", false, now);

        when(startResp.statusCode()).thenReturn(201);
        when(startResp.body()).thenReturn(objectMapper.writeValueAsString(running));
        when(manualResp.statusCode()).thenReturn(201);
        when(manualResp.body()).thenReturn(objectMapper.writeValueAsString(manual));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(startResp, manualResp);

        CollaborationApiClient client = new CollaborationApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        TimeEntryDto started = client.startTimer("jwt", 5L);
        TimeEntryDto logged = client.logManualTime("jwt", 5L, new ManualTimeEntryRequest(now, 60, "Pairing"));

        assertTrue(started.running());
        assertEquals(60, logged.durationMinutes());

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, org.mockito.Mockito.times(2)).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        List<HttpRequest> sent = captor.getAllValues();
        assertTrue(sent.get(0).uri().toString().endsWith("/api/v1/tasks/5/timer/start"));
        assertTrue(sent.get(1).uri().toString().endsWith("/api/v1/tasks/5/time-entries"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void managesSubtasksMultipartAttachmentsAndAutomations() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> subtaskResp = mock(HttpResponse.class);
        HttpResponse<String> uploadResp = mock(HttpResponse.class);
        HttpResponse<String> ruleResp = mock(HttpResponse.class);

        SubtaskDto subtask = new SubtaskDto(3L, 5L, "Write unit test", null, null, null, false, 0, 0L);
        AttachmentDto attachment = new AttachmentDto(
                8L, 5L, 2L, "dev", "spec.txt", "text/plain", 11L, "abc123", Instant.now());
        AutomationRuleDto rule = new AutomationRuleDto(
                12L, 9L, "Auto-label urgent", AutomationTriggerType.TASK_CREATED,
                "{}", "{\"priority\":\"CRITICAL\"}", "{\"addLabel\":\"urgent\"}", true, 2L, 0L,
                Instant.now(), Instant.now()
        );

        when(subtaskResp.statusCode()).thenReturn(201);
        when(subtaskResp.body()).thenReturn(objectMapper.writeValueAsString(subtask));
        when(uploadResp.statusCode()).thenReturn(201);
        when(uploadResp.body()).thenReturn(objectMapper.writeValueAsString(attachment));
        when(ruleResp.statusCode()).thenReturn(201);
        when(ruleResp.body()).thenReturn(objectMapper.writeValueAsString(rule));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(subtaskResp, uploadResp, ruleResp);

        CollaborationApiClient client = new CollaborationApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        SubtaskDto createdSub = client.createSubtask("jwt", 5L, new CreateSubtaskRequest("Write unit test", null, null));
        AttachmentDto uploaded = client.uploadAttachment("jwt", 5L, "spec.txt", "text/plain", "hello world".getBytes());
        AutomationRuleDto createdRule = client.createAutomationRule("jwt", 9L, new CreateAutomationRuleRequest(
                "Auto-label urgent", AutomationTriggerType.TASK_CREATED, "{}",
                "{\"priority\":\"CRITICAL\"}", "{\"addLabel\":\"urgent\"}", true));

        assertEquals(3L, createdSub.id());
        assertEquals("spec.txt", uploaded.originalFilename());
        assertEquals(12L, createdRule.id());

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, org.mockito.Mockito.times(3)).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertTrue(captor.getAllValues().get(1).headers().firstValue("Content-Type")
                .orElse("").startsWith("multipart/form-data; boundary="));
    }

    @Test
    @SuppressWarnings("unchecked")
    void recordsDependencyOverrideReason() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        TaskDependencyDto overridden = new TaskDependencyDto(
                20L, 4L, "KAN-4", "Design API", false, 5L, "KAN-5", "Build Client",
                DependencyType.FINISH_TO_START, false, 1L, "pm", "Hotfix release approved", Instant.now()
        );
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(overridden));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        CollaborationApiClient client = new CollaborationApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        TaskDependencyDto actual = client.recordDependencyOverride(
                "jwt", 20L, new DependencyOverrideRequest("Hotfix release approved"));

        assertEquals("Hotfix release approved", actual.overrideReason());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listsProjectDependencies() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        TaskDependencyDto dep = new TaskDependencyDto(
                20L, 4L, "KAN-4", "Design API", false, 5L, "KAN-5", "Build Client",
                DependencyType.FINISH_TO_START, true, null, null, null, Instant.now()
        );
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(List.of(dep)));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        CollaborationApiClient client = new CollaborationApiClient(
                "http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        List<TaskDependencyDto> deps = client.listProjectDependencies("jwt", 9L);

        assertEquals(1, deps.size());
        assertEquals("KAN-4", deps.get(0).predecessorTaskKey());

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertTrue(captor.getValue().uri().toString().endsWith("/api/v1/projects/9/dependencies"));
    }
}
