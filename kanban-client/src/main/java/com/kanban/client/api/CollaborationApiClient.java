package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.AttachmentDto;
import com.kanban.common.dto.AutomationExecutionDto;
import com.kanban.common.dto.AutomationRuleDto;
import com.kanban.common.dto.ChecklistDto;
import com.kanban.common.dto.ChecklistItemDto;
import com.kanban.common.dto.CommentDto;
import com.kanban.common.dto.CreateAutomationRuleRequest;
import com.kanban.common.dto.CreateChecklistItemRequest;
import com.kanban.common.dto.CreateChecklistRequest;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.CreateDependencyRequest;
import com.kanban.common.dto.CreateSubtaskRequest;
import com.kanban.common.dto.DependencyOverrideRequest;
import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.SubtaskDto;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.common.dto.TimeEntryDto;
import com.kanban.common.dto.UpdateCommentRequest;
import com.kanban.common.dto.UpdateSubtaskRequest;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * HTTP client for task comments, dependencies, live timers, manual work logs, and personal timesheets.
 */
public class CollaborationApiClient {

    private final JsonHttpExecutor http;

    public CollaborationApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public CollaborationApiClient(String baseUrl, Duration requestTimeout, HttpClient httpClient, ObjectMapper objectMapper) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public List<CommentDto> listComments(String accessToken, Long taskId) {
        return http.send("GET", "/api/v1/tasks/" + taskId + "/comments", null, accessToken, new TypeReference<>() {});
    }

    public CommentDto addComment(String accessToken, Long taskId, CreateCommentRequest request) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/comments", request, accessToken, CommentDto.class);
    }

    public CommentDto updateComment(String accessToken, Long commentId, UpdateCommentRequest request) {
        return http.send("PUT", "/api/v1/comments/" + commentId, request, accessToken, CommentDto.class);
    }

    public CommentDto deleteComment(String accessToken, Long commentId) {
        return http.send("DELETE", "/api/v1/comments/" + commentId, null, accessToken, CommentDto.class);
    }

    public List<TaskDependencyDto> listTaskDependencies(String accessToken, Long taskId) {
        return http.send("GET", "/api/v1/tasks/" + taskId + "/dependencies", null, accessToken, new TypeReference<>() {});
    }

    public List<TaskDependencyDto> listProjectDependencies(String accessToken, Long projectId) {
        return http.send("GET", "/api/v1/projects/" + projectId + "/dependencies", null, accessToken,
                new TypeReference<>() {});
    }

    public TaskDependencyDto createDependency(String accessToken, CreateDependencyRequest request) {
        return http.send("POST", "/api/v1/dependencies", request, accessToken, TaskDependencyDto.class);
    }

    public TaskDependencyDto recordDependencyOverride(
            String accessToken, Long dependencyId, DependencyOverrideRequest request) {
        return http.send("POST", "/api/v1/dependencies/" + dependencyId + "/override",
                request, accessToken, TaskDependencyDto.class);
    }

    public void deleteDependency(String accessToken, Long dependencyId) {
        http.send("DELETE", "/api/v1/dependencies/" + dependencyId, null, accessToken, Void.class);
    }

    public List<TimeEntryDto> listTaskTimeEntries(String accessToken, Long taskId) {
        return http.send("GET", "/api/v1/tasks/" + taskId + "/time-entries", null, accessToken, new TypeReference<>() {});
    }

    public TimeEntryDto startTimer(String accessToken, Long taskId) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/timer/start", null, accessToken, TimeEntryDto.class);
    }

    public TimeEntryDto stopTimer(String accessToken, Long taskId) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/timer/stop", null, accessToken, TimeEntryDto.class);
    }

    public TimeEntryDto logManualTime(String accessToken, Long taskId, ManualTimeEntryRequest request) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/time-entries", request, accessToken, TimeEntryDto.class);
    }

    public List<TimeEntryDto> getMyTimesheet(String accessToken) {
        return http.send("GET", "/api/v1/timesheets/me", null, accessToken, new TypeReference<>() {});
    }

    public List<SubtaskDto> listSubtasks(String accessToken, Long taskId) {
        return http.send("GET", "/api/v1/tasks/" + taskId + "/subtasks", null, accessToken, new TypeReference<>() {});
    }

    public SubtaskDto createSubtask(String accessToken, Long taskId, CreateSubtaskRequest request) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/subtasks", request, accessToken, SubtaskDto.class);
    }

    public SubtaskDto updateSubtask(String accessToken, Long taskId, Long subtaskId, UpdateSubtaskRequest request) {
        return http.send("PUT", "/api/v1/tasks/" + taskId + "/subtasks/" + subtaskId, request, accessToken, SubtaskDto.class);
    }

    public void deleteSubtask(String accessToken, Long taskId, Long subtaskId) {
        http.send("DELETE", "/api/v1/tasks/" + taskId + "/subtasks/" + subtaskId, null, accessToken, Void.class);
    }

    public List<ChecklistDto> listChecklists(String accessToken, Long taskId) {
        return http.send("GET", "/api/v1/tasks/" + taskId + "/checklists", null, accessToken, new TypeReference<>() {});
    }

    public ChecklistDto createChecklist(String accessToken, Long taskId, CreateChecklistRequest request) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/checklists", request, accessToken, ChecklistDto.class);
    }

    public ChecklistItemDto addChecklistItem(
            String accessToken, Long taskId, Long checklistId, CreateChecklistItemRequest request) {
        return http.send("POST", "/api/v1/tasks/" + taskId + "/checklists/" + checklistId + "/items",
                request, accessToken, ChecklistItemDto.class);
    }

    public ChecklistItemDto setChecklistItemCompleted(
            String accessToken, Long taskId, Long checklistId, Long itemId, boolean completed) {
        return http.send("POST",
                "/api/v1/tasks/" + taskId + "/checklists/" + checklistId + "/items/" + itemId + "/toggle?completed=" + completed,
                null, accessToken, ChecklistItemDto.class);
    }

    public List<AttachmentDto> listAttachments(String accessToken, Long taskId) {
        return http.send("GET", "/api/v1/tasks/" + taskId + "/attachments", null, accessToken, new TypeReference<>() {});
    }

    public AttachmentDto uploadAttachment(
            String accessToken, Long taskId, String filename, String contentType, byte[] bytes) {
        return http.sendMultipartFile(
                "/api/v1/tasks/" + taskId + "/attachments",
                "file",
                filename,
                contentType,
                bytes,
                accessToken,
                AttachmentDto.class
        );
    }

    public byte[] downloadAttachment(String accessToken, Long attachmentId) {
        return http.sendBytes("GET", "/api/v1/attachments/" + attachmentId + "/download", accessToken);
    }

    public void deleteAttachment(String accessToken, Long attachmentId) {
        http.send("DELETE", "/api/v1/attachments/" + attachmentId, null, accessToken, Void.class);
    }

    public List<AutomationRuleDto> listAutomationRules(String accessToken, Long projectId) {
        return http.send("GET", "/api/v1/projects/" + projectId + "/automations", null, accessToken, new TypeReference<>() {});
    }

    public AutomationRuleDto createAutomationRule(
            String accessToken, Long projectId, CreateAutomationRuleRequest request) {
        return http.send("POST", "/api/v1/projects/" + projectId + "/automations",
                request, accessToken, AutomationRuleDto.class);
    }

    public AutomationRuleDto toggleAutomationRule(String accessToken, Long ruleId, boolean enabled) {
        return http.send("POST", "/api/v1/automations/" + ruleId + "/toggle?enabled=" + enabled,
                null, accessToken, AutomationRuleDto.class);
    }

    public List<AutomationExecutionDto> listAutomationExecutions(String accessToken, Long ruleId) {
        return http.send("GET", "/api/v1/automations/" + ruleId + "/executions", null, accessToken, new TypeReference<>() {});
    }
}
