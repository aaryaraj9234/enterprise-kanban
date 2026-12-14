package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.DomainEventEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Lightweight STOMP 1.2 over Java 21 WebSocket client subscribing to live project updates.
 */
public class StompRealtimeClient {

    private static final Logger log = LoggerFactory.getLogger(StompRealtimeClient.class);

    private final String wsUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final AtomicInteger subSequence = new AtomicInteger(1);

    private volatile WebSocket webSocket;
    private volatile boolean stompConnected;
    private volatile String activeSubId;
    private volatile String activePresenceSubId;
    private volatile Long desiredProjectId;
    private volatile Consumer<DomainEventEnvelope> eventListener;
    private volatile Consumer<String> statusListener;

    public StompRealtimeClient(ClientConfig config) {
        this(
                toWebSocketUrl(config.serverBaseUrl()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public StompRealtimeClient(String wsUrl, HttpClient httpClient, ObjectMapper objectMapper) {
        this.wsUrl = wsUrl;
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    public static String toWebSocketUrl(String serverBaseUrl) {
        String trimmed = serverBaseUrl.endsWith("/")
                ? serverBaseUrl.substring(0, serverBaseUrl.length() - 1)
                : serverBaseUrl;
        if (trimmed.startsWith("https://")) {
            return "wss://" + trimmed.substring("https://".length()) + "/ws";
        }
        if (trimmed.startsWith("http://")) {
            return "ws://" + trimmed.substring("http://".length()) + "/ws";
        }
        return trimmed + "/ws";
    }

    public static String buildConnectFrame() {
        return "CONNECT\naccept-version:1.2\nhost:localhost\n\n\u0000";
    }

    public static String buildSubscribeFrame(String id, String destination) {
        return "SUBSCRIBE\nid:" + id + "\ndestination:" + destination + "\n\n\u0000";
    }

    public static String buildUnsubscribeFrame(String id) {
        return "UNSUBSCRIBE\nid:" + id + "\n\n\u0000";
    }

    public static DomainEventEnvelope parseMessagePayload(String stompFrame, ObjectMapper mapper) {
        if (stompFrame == null || !stompFrame.startsWith("MESSAGE")) {
            return null;
        }
        int sepIndex = stompFrame.indexOf("\n\n");
        int offset = 2;
        if (sepIndex < 0) {
            sepIndex = stompFrame.indexOf("\r\n\r\n");
            offset = 4;
        }
        if (sepIndex < 0) {
            return null;
        }
        String body = stompFrame.substring(sepIndex + offset).replace("\u0000", "").trim();
        if (body.isEmpty()) {
            return null;
        }
        return mapper.readValue(body, DomainEventEnvelope.class);
    }

    public synchronized void connect(
            String accessToken,
            Consumer<DomainEventEnvelope> eventListener,
            Consumer<String> statusListener
    ) {
        disconnect();
        this.eventListener = eventListener;
        this.statusListener = statusListener;
        this.stompConnected = false;

        httpClient.newWebSocketBuilder()
                .header("Authorization", "Bearer " + accessToken)
                .buildAsync(URI.create(wsUrl), new StompListener())
                .thenAccept(ws -> {
                    this.webSocket = ws;
                    ws.sendText(buildConnectFrame(), true);
                })
                .exceptionally(ex -> {
                    log.debug("STOMP WebSocket connection failed: {}", ex.getMessage());
                    if (statusListener != null) {
                        statusListener.accept("Live sync unavailable (" + ex.getMessage() + ")");
                    }
                    return null;
                });
    }

    public synchronized void subscribeProject(Long projectId) {
        this.desiredProjectId = projectId;
        WebSocket ws = this.webSocket;
        if (ws == null || !stompConnected) {
            return;
        }
        if (activeSubId != null) {
            ws.sendText(buildUnsubscribeFrame(activeSubId), true);
            activeSubId = null;
        }
        if (activePresenceSubId != null) {
            ws.sendText(buildUnsubscribeFrame(activePresenceSubId), true);
            activePresenceSubId = null;
        }
        if (projectId != null) {
            String subId = "sub-" + subSequence.getAndIncrement();
            activeSubId = subId;
            ws.sendText(buildSubscribeFrame(subId, "/topic/projects/" + projectId), true);

            String presenceSubId = "sub-" + subSequence.getAndIncrement();
            activePresenceSubId = presenceSubId;
            ws.sendText(buildSubscribeFrame(presenceSubId, "/topic/projects/" + projectId + "/presence"), true);
        }
    }

    public synchronized void disconnect() {
        WebSocket ws = this.webSocket;
        this.webSocket = null;
        this.stompConnected = false;
        this.activeSubId = null;
        this.activePresenceSubId = null;
        if (ws != null) {
            try {
                ws.sendText("DISCONNECT\n\n\u0000", true);
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "Client closing");
            } catch (Exception ignored) {
                // Ignore cleanup failure
            }
        }
    }

    private final class StompListener implements WebSocket.Listener {
        private final StringBuilder buffer = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String text = buffer.toString();
                buffer.setLength(0);
                for (String frame : text.split("\u0000")) {
                    handleFrame(frame.stripLeading());
                }
            }
            webSocket.request(1);
            return CompletableFuture.completedFuture(null);
        }

        private void handleFrame(String frame) {
            if (frame.isEmpty()) {
                return;
            }
            if (frame.startsWith("CONNECTED")) {
                stompConnected = true;
                if (statusListener != null) {
                    statusListener.accept("Live sync connected");
                }
                Long projectId = desiredProjectId;
                if (projectId != null) {
                    subscribeProject(projectId);
                }
                return;
            }
            if (frame.startsWith("MESSAGE")) {
                try {
                    DomainEventEnvelope event = parseMessagePayload(frame, objectMapper);
                    if (event != null && eventListener != null) {
                        eventListener.accept(event);
                    }
                } catch (Exception ex) {
                    log.debug("Failed to parse STOMP event frame: {}", ex.getMessage());
                }
            }
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            stompConnected = false;
            log.debug("STOMP WebSocket error: {}", error.getMessage());
        }
    }
}
