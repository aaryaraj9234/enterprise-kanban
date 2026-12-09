package com.kanban.server;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MigrationScriptTest {

    private static final Pattern CREATE_TABLE_PATTERN =
            Pattern.compile("CREATE\\s+TABLE\\s+([a-zA-Z0-9_]+)\\s*\\(", Pattern.CASE_INSENSITIVE);

    @Test
    void v1SchemaDeclaresAllExpectedCoreTablesWithoutDuplicates() throws IOException {
        String sql;
        try (InputStream in = MigrationScriptTest.class.getResourceAsStream("/db/migration/V1__init_schema.sql")) {
            assertNotNull(in, "V1__init_schema.sql must exist on classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        Set<String> tables = new HashSet<>();
        Matcher matcher = CREATE_TABLE_PATTERN.matcher(sql);
        while (matcher.find()) {
            String tableName = matcher.group(1).toLowerCase();
            assertTrue(tables.add(tableName), "Duplicate CREATE TABLE detected: " + tableName);
        }

        Set<String> requiredTables = Set.of(
                "users", "refresh_tokens", "password_reset_tokens", "notification_preferences",
                "organizations", "organization_members", "teams", "team_members",
                "workspaces", "workspace_members", "projects", "project_members", "invitations",
                "workflows", "workflow_statuses", "workflow_transitions",
                "boards", "board_columns", "tasks", "task_assignees", "task_watchers",
                "labels", "task_labels", "subtasks", "checklists", "checklist_items",
                "task_dependencies", "custom_fields", "comments", "attachments",
                "time_entries", "notifications", "activity_logs",
                "automation_rules", "automation_executions", "saved_filters"
        );

        assertTrue(tables.containsAll(requiredTables), "Missing required tables in V1__init_schema.sql");
        assertEquals(requiredTables.size(), tables.size());
    }
}
