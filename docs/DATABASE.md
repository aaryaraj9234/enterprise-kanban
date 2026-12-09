# Database Architecture & Entity-Relationship Design
## Enterprise Kanban – Phase 3 Specification

---

## 1. Database Strategy

| Store | Engine | Role |
| :--- | :--- | :--- |
| **Primary Backend Store** | **MySQL 8.0+ (InnoDB, `utf8mb4_unicode_ci`)** | Authoritative multi-user persistence, ACID transactions, HikariCP pooling, Flyway migrations, `@Version` optimistic locking. |
| **Client Offline Cache** | **SQLite 3** (`~/.enterprise-kanban/cache.db`) | Read-through offline snapshot cache, FIFO mutation queue, sync conflict audit history. |

---

## 2. Server Entity-Relationship Diagram (MySQL 8)

```mermaid
erDiagram
    USERS ||--o{ REFRESH_TOKENS : owns
    USERS ||--o{ PASSWORD_RESET_TOKENS : requests
    USERS ||--|| NOTIFICATION_PREFERENCES : configures
    USERS ||--o{ ORGANIZATION_MEMBERS : joins
    USERS ||--o{ WORKSPACE_MEMBERS : joins
    USERS ||--o{ PROJECT_MEMBERS : joins
    USERS ||--o{ TASK_ASSIGNEES : assigned_to
    USERS ||--o{ TASK_WATCHERS : watches
    USERS ||--o{ COMMENTS : authors
    USERS ||--o{ TIME_ENTRIES : logs
    USERS ||--o{ NOTIFICATIONS : receives
    USERS ||--o{ SAVED_FILTERS : saves

    ORGANIZATIONS ||--o{ ORGANIZATION_MEMBERS : has
    ORGANIZATIONS ||--o{ TEAMS : has
    TEAMS ||--o{ TEAM_MEMBERS : contains
    ORGANIZATIONS ||--o{ WORKSPACES : owns
    ORGANIZATIONS ||--o{ INVITATIONS : issues
    ORGANIZATIONS ||--o{ ACTIVITY_LOGS : records

    WORKSPACES ||--o{ WORKSPACE_MEMBERS : has
    WORKSPACES ||--o{ PROJECTS : contains

    PROJECTS ||--o{ PROJECT_MEMBERS : has
    PROJECTS ||--o{ WORKFLOWS : defines
    PROJECTS ||--o{ BOARDS : owns
    PROJECTS ||--o{ TASKS : tracks
    PROJECTS ||--o{ LABELS : defines
    PROJECTS ||--o{ CUSTOM_FIELDS : defines
    PROJECTS ||--o{ AUTOMATION_RULES : runs

    WORKFLOWS ||--o{ WORKFLOW_STATUSES : has
    WORKFLOWS ||--o{ WORKFLOW_TRANSITIONS : defines
    WORKFLOW_STATUSES ||--o{ WORKFLOW_TRANSITIONS : from_or_to

    BOARDS ||--o{ BOARD_COLUMNS : contains
    WORKFLOW_STATUSES ||--o{ BOARD_COLUMNS : maps_to
    BOARDS ||--o{ TASKS : hosts
    BOARD_COLUMNS ||--o{ TASKS : groups

    TASKS ||--o{ TASKS : parent_of
    TASKS ||--o{ TASK_ASSIGNEES : assigned
    TASKS ||--o{ TASK_WATCHERS : watched
    TASKS ||--o{ TASK_LABELS : tagged
    LABELS ||--o{ TASK_LABELS : applied_to
    TASKS ||--o{ SUBTASKS : breaks_into
    TASKS ||--o{ CHECKLISTS : has
    CHECKLISTS ||--o{ CHECKLIST_ITEMS : contains
    TASKS ||--o{ TASK_DEPENDENCIES : predecessor_or_successor
    TASKS ||--o{ COMMENTS : discusses
    COMMENTS ||--o{ COMMENTS : replies_to
    TASKS ||--o{ ATTACHMENTS : stores
    TASKS ||--o{ TIME_ENTRIES : tracks

    AUTOMATION_RULES ||--o{ AUTOMATION_EXECUTIONS : logs
```

---

## 3. Client Offline Cache ER Diagram (SQLite)

```mermaid
erDiagram
    CACHED_WORKSPACES ||--o{ CACHED_PROJECTS : contains
    CACHED_PROJECTS ||--o{ CACHED_BOARDS : owns
    CACHED_BOARDS ||--o{ CACHED_COLUMNS : has
    CACHED_BOARDS ||--o{ CACHED_TASKS : caches
    CACHED_TASKS ||--o{ OFFLINE_MUTATION_QUEUE : queues_for
    OFFLINE_MUTATION_QUEUE ||--o{ SYNC_HISTORY : records
```

---

## 4. Server Schema Dictionary & Integrity Rules

### 4.1 Identity & Security (`users`, `refresh_tokens`, `password_reset_tokens`, `notification_preferences`)
- **`users`**: `id` PK, `username` UNIQUE, `email` UNIQUE, `password_hash` (Argon2id/BCrypt), `full_name`, `avatar_path`, `system_role`, `account_status`, `failed_login_attempts`, `locked_until`, `version` (`BIGINT DEFAULT 0`), audit timestamps.
- **`refresh_tokens`**: `token_hash` UNIQUE (SHA-256 of opaque token), `expires_at`, `revoked`, `ON DELETE CASCADE` on `user_id`.
- **`password_reset_tokens`**: `token_hash` UNIQUE, `expires_at`, `used`, `ON DELETE CASCADE` on `user_id`.

### 4.2 Tenant Hierarchy (`organizations`, `organization_members`, `teams`, `team_members`, `invitations`, `workspaces`, `workspace_members`, `projects`, `project_members`)
- Unique membership keys: `(organization_id, user_id)`, `(workspace_id, user_id)`, `(project_id, user_id)`, `(team_id, user_id)`.
- Unique project key per workspace: `UNIQUE(workspace_id, project_key)`.
- `archived` boolean + `version` optimistic lock on `organizations`, `workspaces`, and `projects`.

### 4.3 Workflows & Boards (`workflows`, `workflow_statuses`, `workflow_transitions`, `boards`, `board_columns`)
- `workflow_statuses` carries `code`, `name`, `category` (`TODO`, `IN_PROGRESS`, `DONE`), `color_hex`, `sort_order`, `is_terminal`.
- `workflow_transitions` enforces `UNIQUE(workflow_id, from_status_id, to_status_id)` plus `requires_approval` and `condition_expr`.
- `board_columns` links each column to a `workflow_statuses.id` and tracks `wip_limit` (nullable integer) and `sort_order`.

### 4.4 Tasks, Subtasks, Checklists & Dependencies
- **`tasks`**:
  - `task_key` UNIQUE (e.g., `KAN-101`).
  - `parent_task_id` self-FK (`ON DELETE SET NULL`) for hierarchical subtasks/epics.
  - `version` (`BIGINT NOT NULL DEFAULT 0`) for optimistic concurrency control.
  - Indexes: `idx_tasks_board_col_pos (board_id, column_id, position_index)`, `idx_tasks_proj_status_prio (project_id, status_id, priority)`, `idx_tasks_due_date (due_date)`, `idx_tasks_archived (archived)`.
- **`task_dependencies`**:
  - `dependency_type` (`FINISH_TO_START`, `START_TO_START`, `FINISH_TO_FINISH`, `START_TO_FINISH`).
  - `CHECK (predecessor_task_id <> successor_task_id)` self-loop constraint + `UNIQUE(predecessor_task_id, successor_task_id, dependency_type)`.
  - Multi-hop cycles prevented in `DependencyEngine` via DFS before commit.

### 4.5 Collaboration, Time, Automation, Audit & Saved Filters
- **`comments`**: `parent_comment_id` self-FK for threaded replies, `edited`, `deleted`, `version`.
- **`attachments`**: `stored_filename` (UUID), `sha256_hash`, `size_bytes`, `content_type` (server-validated, never raw client paths).
- **`time_entries`**: supports both live timer (`is_running = TRUE`, `ended_at IS NULL`) and manual entries (`duration_minutes`).
- **`notifications`**: indexed by `(recipient_id, is_read, created_at)` for fast unread inbox queries.
- **`activity_logs`**: append-only audit log indexed by `(organization_id, created_at)` and `(project_id, created_at)`.
- **`automation_rules` & `automation_executions`**: tracks rule JSON definitions and every trigger execution outcome/error.
- **`saved_filters`**: stores named JSON search criteria per user/project.
