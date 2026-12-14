package com.kanban.client.cache;

import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.SyncOperationDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.SyncOperationType;
import com.kanban.common.enums.SyncStatus;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * SQLite offline read cache and FIFO mutation queue store for the Swing desktop client.
 */
public class LocalCacheService {

    private final String jdbcUrl;
    private final ObjectMapper objectMapper;

    public LocalCacheService(Path dbPath) {
        this(dbPath, JsonMapper.builder().build());
    }

    public LocalCacheService(Path dbPath, ObjectMapper objectMapper) {
        try {
            if (dbPath.getParent() != null) {
                Files.createDirectories(dbPath.getParent());
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to create SQLite cache directory", ex);
        }
        this.jdbcUrl = "jdbc:sqlite:" + dbPath.toAbsolutePath();
        this.objectMapper = objectMapper;
        initializeSchema();
    }

    private void initializeSchema() {
        String sql = loadSchemaSql();
        try (Connection conn = openConnection(); Statement stmt = conn.createStatement()) {
            for (String statement : sql.split(";")) {
                String trimmed = statement.trim();
                if (!trimmed.isEmpty()) {
                    stmt.execute(trimmed);
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to initialize SQLite offline cache schema", ex);
        }
    }

    public void cacheWorkspace(WorkspaceDto ws) {
        String sql = "INSERT OR REPLACE INTO cached_workspaces(id, organization_id, name, description, archived, synced_at) " +
                "VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, ws.id());
            ps.setLong(2, ws.organizationId());
            ps.setString(3, ws.name());
            ps.setString(4, ws.description());
            ps.setInt(5, ws.archived() ? 1 : 0);
            ps.setString(6, Instant.now().toString());
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to cache workspace", ex);
        }
    }

    public void cacheProject(ProjectDto p) {
        String sql = "INSERT OR REPLACE INTO cached_projects(id, workspace_id, project_key, name, description, due_date, progress_percent, archived, synced_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, p.id());
            ps.setLong(2, p.workspaceId());
            ps.setString(3, p.projectKey());
            ps.setString(4, p.name());
            ps.setString(5, p.description());
            ps.setString(6, p.dueDate() != null ? p.dueDate().toString() : null);
            ps.setDouble(7, p.progressPercent() != null ? p.progressPercent().doubleValue() : 0.0);
            ps.setInt(8, p.archived() ? 1 : 0);
            ps.setString(9, Instant.now().toString());
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to cache project", ex);
        }
    }

    public void cacheBoard(BoardDto board) {
        String boardSql = "INSERT OR REPLACE INTO cached_boards(id, project_id, workflow_id, name, archived, synced_at) " +
                "VALUES (?, ?, ?, ?, ?, ?)";
        String colSql = "INSERT OR REPLACE INTO cached_columns(id, board_id, status_id, name, sort_order, wip_limit) " +
                "VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = openConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(boardSql)) {
                ps.setLong(1, board.id());
                ps.setLong(2, board.projectId());
                ps.setLong(3, board.workflowId());
                ps.setString(4, board.name());
                ps.setInt(5, board.archived() ? 1 : 0);
                ps.setString(6, Instant.now().toString());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(colSql)) {
                for (BoardColumnDto col : board.columns()) {
                    ps.setLong(1, col.id());
                    ps.setLong(2, board.id());
                    ps.setLong(3, col.statusId());
                    ps.setString(4, col.name());
                    ps.setInt(5, col.sortOrder());
                    if (col.wipLimit() != null) {
                        ps.setInt(6, col.wipLimit());
                    } else {
                        ps.setNull(6, java.sql.Types.INTEGER);
                    }
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            conn.commit();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to cache board", ex);
        }
    }

    public void cacheBoardTasks(Long boardId, List<TaskDto> tasks) {
        String deleteSql = "DELETE FROM cached_tasks WHERE board_id = ?";
        String insertSql = "INSERT OR REPLACE INTO cached_tasks(" +
                "id, task_key, project_id, board_id, column_id, status_id, title, description, priority, " +
                "start_date, due_date, estimated_hours, actual_hours, position_index, version, payload_json, synced_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = openConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                del.setLong(1, boardId);
                del.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                String now = Instant.now().toString();
                for (TaskDto t : tasks) {
                    ps.setLong(1, t.id());
                    ps.setString(2, t.taskKey());
                    ps.setLong(3, t.projectId());
                    ps.setLong(4, t.boardId());
                    ps.setLong(5, t.columnId());
                    ps.setLong(6, t.statusId());
                    ps.setString(7, t.title());
                    ps.setString(8, t.description());
                    ps.setString(9, t.priority().name());
                    ps.setString(10, t.startDate() != null ? t.startDate().toString() : null);
                    ps.setString(11, t.dueDate() != null ? t.dueDate().toString() : null);
                    if (t.estimatedHours() != null) {
                        ps.setDouble(12, t.estimatedHours().doubleValue());
                    } else {
                        ps.setNull(12, java.sql.Types.REAL);
                    }
                    ps.setDouble(13, t.actualHours() != null ? t.actualHours().doubleValue() : 0.0);
                    ps.setInt(14, t.positionIndex());
                    ps.setLong(15, t.version());
                    ps.setString(16, objectMapper.writeValueAsString(t));
                    ps.setString(17, now);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            conn.commit();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to cache board tasks", ex);
        }
    }

    public List<WorkspaceDto> listCachedWorkspaces(Long orgId) {
        String sql = "SELECT id, organization_id, name, description, archived, synced_at " +
                "FROM cached_workspaces WHERE organization_id = ? AND archived = 0 ORDER BY name ASC";
        List<WorkspaceDto> list = new ArrayList<>();
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, orgId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Instant ts = Instant.parse(rs.getString(6));
                    list.add(new WorkspaceDto(
                            rs.getLong(1), rs.getLong(2), rs.getString(3), null,
                            rs.getString(4), rs.getInt(5) == 1, 0L, ts, ts));
                }
            }
            return list;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to read cached workspaces", ex);
        }
    }

    public List<ProjectDto> listCachedProjects(Long workspaceId, boolean includeArchived) {
        String sql = "SELECT id, workspace_id, project_key, name, description, due_date, progress_percent, archived, synced_at " +
                "FROM cached_projects WHERE workspace_id = ?"
                + (includeArchived ? "" : " AND archived = 0") + " ORDER BY name ASC";
        List<ProjectDto> list = new ArrayList<>();
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, workspaceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String dueStr = rs.getString(6);
                    LocalDate due = dueStr != null && !dueStr.isBlank() ? LocalDate.parse(dueStr) : null;
                    Instant ts = Instant.parse(rs.getString(9));
                    list.add(new ProjectDto(
                            rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), null, null, null, null, due,
                            BigDecimal.valueOf(rs.getDouble(7)), false, rs.getInt(8) == 1, 0L, ts, ts));
                }
            }
            return list;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to read cached projects", ex);
        }
    }

    public List<BoardDto> listCachedBoards(Long projectId, boolean includeArchived) {
        String boardSql = "SELECT id, project_id, workflow_id, name, archived, synced_at " +
                "FROM cached_boards WHERE project_id = ?"
                + (includeArchived ? "" : " AND archived = 0") + " ORDER BY name ASC";
        String colSql = "SELECT id, board_id, status_id, name, sort_order, wip_limit " +
                "FROM cached_columns WHERE board_id = ? ORDER BY sort_order ASC";
        List<BoardDto> boards = new ArrayList<>();
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(boardSql)) {
            ps.setLong(1, projectId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long boardId = rs.getLong(1);
                    Instant ts = Instant.parse(rs.getString(6));
                    List<BoardColumnDto> cols = new ArrayList<>();
                    try (PreparedStatement cps = conn.prepareStatement(colSql)) {
                        cps.setLong(1, boardId);
                        try (ResultSet crs = cps.executeQuery()) {
                            while (crs.next()) {
                                int rawWip = crs.getInt(6);
                                Integer wip = crs.wasNull() ? null : rawWip;
                                cols.add(new BoardColumnDto(
                                        crs.getLong(1), crs.getLong(2), crs.getLong(3),
                                        null, null, null, crs.getString(4),
                                        crs.getInt(5), wip, 0L, 0L));
                            }
                        }
                    }
                    boards.add(new BoardDto(
                            boardId, rs.getLong(2), rs.getLong(3), "Cached Workflow",
                            rs.getString(4), false, rs.getInt(5) == 1, 0L, ts, ts, cols));
                }
            }
            return boards;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to read cached boards", ex);
        }
    }

    public List<TaskDto> listCachedBoardTasks(Long boardId) {
        String sql = "SELECT payload_json FROM cached_tasks WHERE board_id = ? ORDER BY column_id ASC, position_index ASC, id ASC";
        List<TaskDto> tasks = new ArrayList<>();
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, boardId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tasks.add(objectMapper.readValue(rs.getString(1), TaskDto.class));
                }
            }
            return tasks;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to read cached tasks", ex);
        }
    }

    public void enqueueMutation(SyncOperationDto op) {
        String sql = "INSERT INTO offline_mutation_queue(" +
                "operation_id, operation_type, entity_type, entity_id, base_version, payload_json, status, retry_count, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, 'PENDING', 0, ?)";
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, op.operationId());
            ps.setString(2, op.operationType().name());
            ps.setString(3, "TASK");
            ps.setLong(4, op.entityId());
            if (op.baseVersion() != null) {
                ps.setLong(5, op.baseVersion());
            } else {
                ps.setNull(5, java.sql.Types.INTEGER);
            }
            ps.setString(6, op.payloadJson());
            ps.setString(7, Instant.now().toString());
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to enqueue offline mutation", ex);
        }
    }

    public List<SyncOperationDto> listPendingMutations() {
        String sql = "SELECT operation_id, operation_type, entity_id, base_version, payload_json " +
                "FROM offline_mutation_queue WHERE status = 'PENDING' ORDER BY id ASC";
        List<SyncOperationDto> list = new ArrayList<>();
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long rawVersion = rs.getLong(4);
                Long baseVersion = rs.wasNull() ? null : rawVersion;
                list.add(new SyncOperationDto(
                        rs.getString(1),
                        SyncOperationType.valueOf(rs.getString(2)),
                        rs.getLong(3),
                        baseVersion,
                        rs.getString(5)
                ));
            }
            return list;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to read pending mutations", ex);
        }
    }

    public void recordMutationOutcome(String operationId, SyncStatus status, String details) {
        String updateSql = "UPDATE offline_mutation_queue SET status = ?, retry_count = retry_count + 1, last_error = ? WHERE operation_id = ?";
        String historySql = "INSERT INTO sync_history(operation_id, outcome, details, synced_at) VALUES (?, ?, ?, ?)";
        try (Connection conn = openConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                ps.setString(1, status.name());
                ps.setString(2, status == SyncStatus.SYNCED ? null : details);
                ps.setString(3, operationId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(historySql)) {
                ps.setString(1, operationId);
                ps.setString(2, status.name());
                ps.setString(3, details);
                ps.setString(4, Instant.now().toString());
                ps.executeUpdate();
            }
            conn.commit();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to record sync outcome", ex);
        }
    }

    public List<QueuedMutationEntry> listQueuedMutations() {
        String sql = "SELECT operation_id, operation_type, entity_id, base_version, payload_json, status, retry_count, last_error " +
                "FROM offline_mutation_queue WHERE status IN ('PENDING', 'CONFLICT', 'FAILED') ORDER BY id ASC";
        List<QueuedMutationEntry> entries = new ArrayList<>();
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long rawVersion = rs.getLong(4);
                Long baseVersion = rs.wasNull() ? null : rawVersion;
                entries.add(new QueuedMutationEntry(
                        rs.getString(1),
                        SyncOperationType.valueOf(rs.getString(2)),
                        rs.getLong(3),
                        baseVersion,
                        rs.getString(5),
                        SyncStatus.valueOf(rs.getString(6)),
                        rs.getInt(7),
                        rs.getString(8)
                ));
            }
            return entries;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to read queued mutations", ex);
        }
    }

    public void retryMutation(String operationId, Long newBaseVersion) {
        String sql = "UPDATE offline_mutation_queue SET status = 'PENDING', base_version = ?, last_error = NULL WHERE operation_id = ?";
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            if (newBaseVersion != null) {
                ps.setLong(1, newBaseVersion);
            } else {
                ps.setNull(1, java.sql.Types.INTEGER);
            }
            ps.setString(2, operationId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to reset mutation for retry", ex);
        }
    }

    public void discardMutation(String operationId) {
        String sql = "DELETE FROM offline_mutation_queue WHERE operation_id = ?";
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, operationId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to discard mutation", ex);
        }
    }

    public record QueuedMutationEntry(
            String operationId,
            SyncOperationType operationType,
            long entityId,
            Long baseVersion,
            String payloadJson,
            SyncStatus status,
            int retryCount,
            String lastError
    ) {
    }

    private Connection openConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(jdbcUrl);
        try (Statement s = conn.createStatement()) {
            s.execute("PRAGMA foreign_keys = ON");
        }
        return conn;
    }

    private String loadSchemaSql() {
        try (InputStream in = LocalCacheService.class.getResourceAsStream("/db/client_cache_schema.sql")) {
            if (in == null) {
                throw new IllegalStateException("Missing /db/client_cache_schema.sql on classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to read SQLite schema resource", ex);
        }
    }
}
