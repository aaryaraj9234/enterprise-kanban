package com.kanban.client.cache;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientSchemaTest {

    @TempDir
    Path tempDir;

    @Test
    void sqliteOfflineCacheSchemaExecutesCleanly() throws IOException, SQLException {
        String sql;
        try (InputStream in = ClientSchemaTest.class.getResourceAsStream("/db/client_cache_schema.sql")) {
            assertNotNull(in, "client_cache_schema.sql must exist on classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        Path dbFile = tempDir.resolve("test-cache.db");
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile);
             Statement stmt = conn.createStatement()) {
            for (String statement : sql.split(";")) {
                String trimmed = statement.trim();
                if (!trimmed.isEmpty()) {
                    stmt.execute(trimmed);
                }
            }

            Set<String> tables = new HashSet<>();
            try (ResultSet rs = stmt.executeQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")) {
                while (rs.next()) {
                    tables.add(rs.getString("name"));
                }
            }

            assertTrue(tables.containsAll(Set.of(
                    "cached_workspaces",
                    "cached_projects",
                    "cached_boards",
                    "cached_columns",
                    "cached_tasks",
                    "offline_mutation_queue",
                    "sync_history"
            )));
        }
    }
}
