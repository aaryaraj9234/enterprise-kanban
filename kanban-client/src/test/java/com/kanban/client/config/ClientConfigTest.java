package com.kanban.client.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ClientConfigTest {

    @Test
    void loadsDefaultPropertiesCleanly() {
        ClientConfig config = ClientConfig.loadDefault();
        assertEquals("http://localhost:8080", config.serverBaseUrl());
        assertEquals(5, config.connectTimeoutSeconds());
        assertEquals(15, config.requestTimeoutSeconds());
        assertEquals(ClientConfig.ThemeMode.DARK, config.defaultTheme());
        assertNotNull(config.localCachePath());
    }
}
