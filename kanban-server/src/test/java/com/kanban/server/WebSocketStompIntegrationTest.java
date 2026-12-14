package com.kanban.server;

import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateOrganizationRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.CreateWorkspaceRequest;
import com.kanban.common.dto.DomainEventEnvelope;
import com.kanban.common.dto.OrganizationDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WebSocketStompIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestDatabaseCleaner databaseCleaner;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
    }

    @Test
    void authenticatedWebSocketClientReceivesRealTimeTaskCreatedEvent() throws Exception {
        AuthResponse auth = post("/api/v1/auth/register", null,
                new RegisterRequest("ws_user", "ws_user@example.com", "StrongPass123!", "WS User"),
                AuthResponse.class);
        String token = auth.accessToken();

        OrganizationDto org = post("/api/v1/organizations", token,
                new CreateOrganizationRequest("WS Org", null, null), OrganizationDto.class);
        WorkspaceDto ws = post("/api/v1/organizations/" + org.id() + "/workspaces", token,
                new CreateWorkspaceRequest("WS Space", null, null), WorkspaceDto.class);
        ProjectDto project = post("/api/v1/workspaces/" + ws.id() + "/projects", token,
                new CreateProjectRequest("WSP", "WS Project", null, null, null, null, null, false), ProjectDto.class);
        BoardDto board = post("/api/v1/projects/" + project.id() + "/boards", token,
                new CreateBoardRequest("Live Board", null, false), BoardDto.class);

        CountDownLatch connectedLatch = new CountDownLatch(1);
        CountDownLatch messageLatch = new CountDownLatch(1);
        AtomicReference<DomainEventEnvelope> receivedEvent = new AtomicReference<>();

        WebSocket wsConn = httpClient.newWebSocketBuilder()
                .header("Authorization", "Bearer " + token)
                .buildAsync(URI.create("ws://localhost:" + port + "/ws"), new WebSocket.Listener() {
                    private final StringBuilder buffer = new StringBuilder();

                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        buffer.append(data);
                        if (last) {
                            String full = buffer.toString();
                            buffer.setLength(0);
                            for (String frame : full.split("\u0000")) {
                                String trimmed = frame.stripLeading();
                                if (trimmed.startsWith("CONNECTED")) {
                                    connectedLatch.countDown();
                                } else if (trimmed.startsWith("MESSAGE")) {
                                    int idx = trimmed.indexOf("\n\n");
                                    int offset = 2;
                                    if (idx < 0) {
                                        idx = trimmed.indexOf("\r\n\r\n");
                                        offset = 4;
                                    }
                                    if (idx >= 0) {
                                        String body = trimmed.substring(idx + offset).trim();
                                        receivedEvent.set(objectMapper.readValue(body, DomainEventEnvelope.class));
                                        messageLatch.countDown();
                                    }
                                }
                            }
                        }
                        webSocket.request(1);
                        return CompletableFuture.completedFuture(null);
                    }
                }).get(5, TimeUnit.SECONDS);

        try {
            wsConn.sendText("CONNECT\naccept-version:1.2\nhost:localhost\n\n\u0000", true);
            assertTrue(connectedLatch.await(5, TimeUnit.SECONDS), "STOMP CONNECTED frame not received");

            wsConn.sendText("SUBSCRIBE\nid:sub-1\ndestination:/topic/projects/" + project.id() + "\n\n\u0000", true);
            Thread.sleep(300);

            TaskDto created = post("/api/v1/boards/" + board.id() + "/tasks", token,
                    new CreateTaskRequest(null, null, "Live Event Task", null, TaskType.STANDARD,
                            TaskPriority.HIGH, null, null, null, null, null, null, null, null),
                    TaskDto.class);

            assertTrue(messageLatch.await(5, TimeUnit.SECONDS), "STOMP MESSAGE frame not received");
            DomainEventEnvelope event = receivedEvent.get();
            assertNotNull(event);
            assertEquals("TASK_CREATED", event.eventType());
            assertEquals(project.id(), event.projectId());
            assertEquals(created.id(), event.entityId());
            assertEquals("ws_user", event.actorUsername());

            HttpResponse<String> presenceRes = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create("http://localhost:" + port + "/api/v1/projects/" + project.id() + "/presence"))
                            .header("Authorization", "Bearer " + token)
                            .header("Accept", "application/json")
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, presenceRes.statusCode());
            assertTrue(presenceRes.body().contains("ws_user"),
                    "Expected ws_user in active project presence: " + presenceRes.body());
        } finally {
            wsConn.sendText("DISCONNECT\n\n\u0000", true);
            wsConn.sendClose(WebSocket.NORMAL_CLOSURE, "done");
        }
    }

    private <T> T post(String path, String bearerToken, Object body, Class<T> responseType) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        if (bearerToken != null) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        assertTrue(response.statusCode() >= 200 && response.statusCode() < 300,
                "Unexpected status " + response.statusCode() + " from " + path + ": " + response.body());
        return objectMapper.readValue(response.body(), responseType);
    }
}
