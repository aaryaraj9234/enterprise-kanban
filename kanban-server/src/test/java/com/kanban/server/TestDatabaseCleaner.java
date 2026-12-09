package com.kanban.server;

import com.kanban.server.security.AuthRateLimitFilter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resets test database tables in strict child-to-parent foreign-key order between test runs.
 */
@Component
public class TestDatabaseCleaner {

    private final JdbcTemplate jdbcTemplate;
    private final AuthRateLimitFilter authRateLimitFilter;

    public TestDatabaseCleaner(JdbcTemplate jdbcTemplate, AuthRateLimitFilter authRateLimitFilter) {
        this.jdbcTemplate = jdbcTemplate;
        this.authRateLimitFilter = authRateLimitFilter;
    }

    @Transactional
    public void clean() {
        jdbcTemplate.execute("DELETE FROM automation_executions");
        jdbcTemplate.execute("DELETE FROM automation_rules");
        jdbcTemplate.execute("DELETE FROM saved_filters");
        jdbcTemplate.execute("DELETE FROM time_entries");
        jdbcTemplate.execute("DELETE FROM notifications");
        jdbcTemplate.execute("DELETE FROM notification_preferences");
        jdbcTemplate.execute("DELETE FROM attachments");
        jdbcTemplate.execute("UPDATE comments SET parent_comment_id = NULL");
        jdbcTemplate.execute("DELETE FROM comments");
        jdbcTemplate.execute("DELETE FROM task_dependencies");
        jdbcTemplate.execute("DELETE FROM checklist_items");
        jdbcTemplate.execute("DELETE FROM checklists");
        jdbcTemplate.execute("DELETE FROM subtasks");
        jdbcTemplate.execute("DELETE FROM task_labels");
        jdbcTemplate.execute("DELETE FROM task_watchers");
        jdbcTemplate.execute("DELETE FROM task_assignees");
        jdbcTemplate.execute("UPDATE tasks SET parent_task_id = NULL");
        jdbcTemplate.execute("DELETE FROM tasks");
        jdbcTemplate.execute("DELETE FROM labels");

        jdbcTemplate.execute("DELETE FROM board_columns");
        jdbcTemplate.execute("DELETE FROM boards");
        jdbcTemplate.execute("DELETE FROM workflow_transitions");
        jdbcTemplate.execute("DELETE FROM workflow_statuses");
        jdbcTemplate.execute("DELETE FROM workflows");

        jdbcTemplate.execute("DELETE FROM activity_logs");
        jdbcTemplate.execute("DELETE FROM invitations");
        jdbcTemplate.execute("DELETE FROM project_members");
        jdbcTemplate.execute("DELETE FROM projects");
        jdbcTemplate.execute("DELETE FROM workspace_members");
        jdbcTemplate.execute("DELETE FROM workspaces");
        jdbcTemplate.execute("DELETE FROM team_members");
        jdbcTemplate.execute("DELETE FROM teams");
        jdbcTemplate.execute("DELETE FROM organization_members");
        jdbcTemplate.execute("DELETE FROM organizations");

        jdbcTemplate.execute("DELETE FROM password_reset_tokens");
        jdbcTemplate.execute("DELETE FROM refresh_tokens");
        jdbcTemplate.execute("DELETE FROM users");

        authRateLimitFilter.resetBuckets();
    }
}
