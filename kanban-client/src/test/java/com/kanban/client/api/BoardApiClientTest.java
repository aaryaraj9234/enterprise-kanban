package com.kanban.client.api;

import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardColumnRequest;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateWorkflowStatusRequest;
import com.kanban.common.dto.CreateWorkflowTransitionRequest;
import com.kanban.common.dto.DuplicateBoardRequest;
import com.kanban.common.dto.UpdateBoardColumnRequest;
import com.kanban.common.dto.WorkflowStatusDto;
import com.kanban.common.dto.WorkflowTransitionDto;
import com.kanban.common.enums.WorkflowStatusCategory;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BoardApiClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void createBoardPostsAndParsesColumns() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        BoardDto expected = new BoardDto(
                7L, 3L, 1L, "Default Workflow", "Sprint Board", false, false, 0L,
                Instant.now(), Instant.now(),
                List.of(new BoardColumnDto(10L, 7L, 2L, "TO_DO", WorkflowStatusCategory.TODO,
                        "#3B82F6", "To Do", 0, 5, 0L, 0L))
        );

        when(response.statusCode()).thenReturn(201);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(expected));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        BoardApiClient client = new BoardApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        BoardDto actual = client.createBoard("jwt", 3L, new CreateBoardRequest("Sprint Board", null, false));

        assertEquals("Sprint Board", actual.name());
        assertEquals(1, actual.columns().size());
        assertEquals(5, actual.columns().get(0).wipLimit());

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("http://localhost:8080/api/v1/projects/3/boards", captor.getValue().uri().toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateColumnSendsPutRequest() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        BoardColumnDto expected = new BoardColumnDto(10L, 7L, 2L, "IN_PROGRESS",
                WorkflowStatusCategory.IN_PROGRESS, "#F59E0B", "Active", 1, 3, 0L, 1L);

        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(expected));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        BoardApiClient client = new BoardApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        BoardColumnDto actual = client.updateColumn("jwt", 7L, 10L, new UpdateBoardColumnRequest("Active", 3, 0L));

        assertEquals(3, actual.wipLimit());
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("http://localhost:8080/api/v1/boards/7/columns/10", captor.getValue().uri().toString());
        assertEquals("PUT", captor.getValue().method());
    }

    @Test
    @SuppressWarnings("unchecked")
    void addsWorkflowStatusAndTransition() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> statusResp = mock(HttpResponse.class);
        HttpResponse<String> transResp = mock(HttpResponse.class);

        WorkflowStatusDto status = new WorkflowStatusDto(11L, 4L, "QA", "QA Review",
                WorkflowStatusCategory.IN_PROGRESS, "#8B5CF6", 2, false);
        WorkflowTransitionDto transition = new WorkflowTransitionDto(
                21L, 4L, 10L, "DEV", 11L, "QA", true, "REQUIRE_ASSIGNEE, REQUIRE_DUE_DATE");

        when(statusResp.statusCode()).thenReturn(201);
        when(statusResp.body()).thenReturn(objectMapper.writeValueAsString(status));
        when(transResp.statusCode()).thenReturn(201);
        when(transResp.body()).thenReturn(objectMapper.writeValueAsString(transition));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(statusResp, transResp);

        BoardApiClient client = new BoardApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        WorkflowStatusDto createdStatus = client.addWorkflowStatus("jwt", 4L,
                new CreateWorkflowStatusRequest("QA", "QA Review", WorkflowStatusCategory.IN_PROGRESS, "#8B5CF6", 2, false));
        WorkflowTransitionDto createdTrans = client.addWorkflowTransition("jwt", 4L,
                new CreateWorkflowTransitionRequest(10L, 11L, true, "REQUIRE_ASSIGNEE, REQUIRE_DUE_DATE"));

        assertEquals("QA", createdStatus.code());
        assertEquals(21L, createdTrans.id());
        assertEquals("REQUIRE_ASSIGNEE, REQUIRE_DUE_DATE", createdTrans.conditionExpr());
    }

    @Test
    @SuppressWarnings("unchecked")
    void duplicatesAndArchivesBoard() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> dupResp = mock(HttpResponse.class);
        HttpResponse<String> archResp = mock(HttpResponse.class);

        BoardDto duplicated = new BoardDto(
                9L, 3L, 1L, "Default", "Cloned Board", false, false, 0L,
                Instant.now(), Instant.now(), List.of());
        BoardDto archived = new BoardDto(
                9L, 3L, 1L, "Default", "Cloned Board", false, true, 1L,
                Instant.now(), Instant.now(), List.of());

        when(dupResp.statusCode()).thenReturn(201);
        when(dupResp.body()).thenReturn(objectMapper.writeValueAsString(duplicated));
        when(archResp.statusCode()).thenReturn(200);
        when(archResp.body()).thenReturn(objectMapper.writeValueAsString(archived));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(dupResp, archResp);

        BoardApiClient client = new BoardApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        BoardDto dupResult = client.duplicateBoard("jwt", 7L, new DuplicateBoardRequest("Cloned Board"));
        BoardDto archResult = client.setArchived("jwt", 9L, true);

        assertEquals("Cloned Board", dupResult.name());
        assertEquals(true, archResult.archived());

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, org.mockito.Mockito.times(2)).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("http://localhost:8080/api/v1/boards/7/duplicate", captor.getAllValues().get(0).uri().toString());
        assertEquals("http://localhost:8080/api/v1/boards/9/archive", captor.getAllValues().get(1).uri().toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void addsBoardColumn() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> colResp = mock(HttpResponse.class);
        BoardColumnDto added = new BoardColumnDto(15L, 7L, 4L, "QA",
                WorkflowStatusCategory.IN_PROGRESS, "#8B5CF6", "QA Gate", 3, 2, 0L, 0L);

        when(colResp.statusCode()).thenReturn(201);
        when(colResp.body()).thenReturn(objectMapper.writeValueAsString(added));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(colResp);

        BoardApiClient client = new BoardApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        BoardColumnDto actual = client.addColumn("jwt", 7L, new CreateBoardColumnRequest(4L, "QA Gate", 2));

        assertEquals("QA Gate", actual.name());
        assertEquals(2, actual.wipLimit());
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("http://localhost:8080/api/v1/boards/7/columns", captor.getValue().uri().toString());
    }
}
