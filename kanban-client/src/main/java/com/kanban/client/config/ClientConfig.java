package com.kanban.client.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Immutable desktop client configuration loaded from classpath properties and environment overrides.
 */
public final class ClientConfig {

    private final String serverBaseUrl;
    private final int connectTimeoutSeconds;
    private final int requestTimeoutSeconds;
    private final ThemeMode defaultTheme;
    private final Path localCachePath;

    public enum ThemeMode {
        LIGHT,
        DARK
    }

    private ClientConfig(
            String serverBaseUrl,
            int connectTimeoutSeconds,
            int requestTimeoutSeconds,
            ThemeMode defaultTheme,
            Path localCachePath
    ) {
        this.serverBaseUrl = serverBaseUrl;
        this.connectTimeoutSeconds = connectTimeoutSeconds;
        this.requestTimeoutSeconds = requestTimeoutSeconds;
        this.defaultTheme = defaultTheme;
        this.localCachePath = localCachePath;
    }

    public static ClientConfig loadDefault() {
        Properties props = new Properties();
        try (InputStream in = ClientConfig.class.getResourceAsStream("/client.properties")) {
            if (in != null) {
                props.load(in);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load client.properties", ex);
        }

        String url = System.getProperty(
                "kanban.server.url",
                props.getProperty("kanban.server.url", "http://localhost:8080")
        );
        int connectTimeout = Integer.parseInt(props.getProperty("kanban.client.connectTimeoutSeconds", "5"));
        int requestTimeout = Integer.parseInt(props.getProperty("kanban.client.requestTimeoutSeconds", "15"));
        ThemeMode theme = ThemeMode.valueOf(
                props.getProperty("kanban.client.defaultTheme", "DARK").trim().toUpperCase()
        );
        Path cachePath = Path.of(
                System.getProperty("user.home"),
                ".enterprise-kanban",
                "cache.db"
        );

        return new ClientConfig(url, connectTimeout, requestTimeout, theme, cachePath);
    }

    public String serverBaseUrl() {
        return serverBaseUrl;
    }

    public int connectTimeoutSeconds() {
        return connectTimeoutSeconds;
    }

    public int requestTimeoutSeconds() {
        return requestTimeoutSeconds;
    }

    public ThemeMode defaultTheme() {
        return defaultTheme;
    }

    public Path localCachePath() {
        return localCachePath;
    }
}
