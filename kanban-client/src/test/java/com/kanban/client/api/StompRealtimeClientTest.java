package com.kanban.client.api;

import com.kanban.common.dto.DomainEventEnvelope;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StompRealtimeClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    void convertsHttpUrlsToWebSocketEndpoints() {
        assertEquals("ws://localhost:8080/ws", StompRealtimeClient.toWebSocketUrl("http://localhost:8080"));
        assertEquals("wss://kanban.example.com/ws", StompRealtimeClient.toWebSocketUrl("https://kanban.example.com/"));
    }

    @Test
    void formatsStompFramesAndParsesDomainEventMessages() {
        String connect = StompRealtimeClient.buildConnectFrame();
        assertTrue(connect.startsWith("CONNECT\naccept-version:1.2"));
        assertTrue(connect.endsWith("\u0000"));

        String sub = StompRealtimeClient.buildSubscribeFrame("sub-1", "/topic/projects/9");
        assertTrue(sub.contains("id:sub-1"));
        assertTrue(sub.contains("destination:/topic/projects/9"));

        DomainEventEnvelope payload = new DomainEventEnvelope(
                "TASK_MOVED", 9L, 3L, 42L, "dev1", 2L, "Moved KAN-42", Instant.parse("2026-12-12T05:00:00Z")
        );
        String frame = "MESSAGE\ndestination:/topic/projects/9\n\n"
                + objectMapper.writeValueAsString(payload) + "\u0000";

        DomainEventEnvelope parsed = StompRealtimeClient.parseMessagePayload(frame, objectMapper);
        assertNotNull(parsed);
        assertEquals("TASK_MOVED", parsed.eventType());
        assertEquals(42L, parsed.entityId());
        assertEquals("dev1", parsed.actorUsername());
        assertNull(StompRealtimeClient.parseMessagePayload("CONNECTED\nversion:1.2\n\n\u0000", objectMapper));
    }
}
