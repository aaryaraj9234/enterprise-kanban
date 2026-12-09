-- Enterprise Kanban Client - SQLite Offline Cache & Sync Queue Schema

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS cached_workspaces (
    id INTEGER PRIMARY KEY,
    organization_id INTEGER NOT NULL,
    name TEXT NOT NULL,
    description TEXT,
    archived INTEGER NOT NULL DEFAULT 0,
    synced_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS cached_projects (
    id INTEGER PRIMARY KEY,
    workspace_id INTEGER NOT NULL,
    project_key TEXT NOT NULL,
    name TEXT NOT NULL,
    description TEXT,
    due_date TEXT,
    progress_percent REAL NOT NULL DEFAULT 0.0,
    archived INTEGER NOT NULL DEFAULT 0,
    synced_at TEXT NOT NULL,
    FOREIGN KEY (workspace_id) REFERENCES cached_workspaces (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS cached_boards (
    id INTEGER PRIMARY KEY,
    project_id INTEGER NOT NULL,
    workflow_id INTEGER NOT NULL,
    name TEXT NOT NULL,
    archived INTEGER NOT NULL DEFAULT 0,
    synced_at TEXT NOT NULL,
    FOREIGN KEY (project_id) REFERENCES cached_projects (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS cached_columns (
    id INTEGER PRIMARY KEY,
    board_id INTEGER NOT NULL,
    status_id INTEGER NOT NULL,
    name TEXT NOT NULL,
    sort_order INTEGER NOT NULL,
    wip_limit INTEGER,
    FOREIGN KEY (board_id) REFERENCES cached_boards (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS cached_tasks (
    id INTEGER PRIMARY KEY,
    task_key TEXT NOT NULL UNIQUE,
    project_id INTEGER NOT NULL,
    board_id INTEGER NOT NULL,
    column_id INTEGER NOT NULL,
    status_id INTEGER NOT NULL,
    title TEXT NOT NULL,
    description TEXT,
    priority TEXT NOT NULL,
    start_date TEXT,
    due_date TEXT,
    estimated_hours REAL,
    actual_hours REAL NOT NULL DEFAULT 0.0,
    position_index INTEGER NOT NULL DEFAULT 0,
    version INTEGER NOT NULL DEFAULT 0,
    payload_json TEXT NOT NULL,
    synced_at TEXT NOT NULL,
    FOREIGN KEY (board_id) REFERENCES cached_boards (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_cached_tasks_board_col
    ON cached_tasks (board_id, column_id, position_index);

CREATE TABLE IF NOT EXISTS offline_mutation_queue (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    operation_id TEXT NOT NULL UNIQUE,
    operation_type TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id INTEGER NOT NULL,
    base_version INTEGER,
    payload_json TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING',
    retry_count INTEGER NOT NULL DEFAULT 0,
    last_error TEXT,
    created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_offline_queue_status
    ON offline_mutation_queue (status, id);

CREATE TABLE IF NOT EXISTS sync_history (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    operation_id TEXT NOT NULL,
    outcome TEXT NOT NULL,
    details TEXT,
    synced_at TEXT NOT NULL
);
