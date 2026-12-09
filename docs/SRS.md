# Software Requirements Specification (SRS)
## Enterprise Kanban – Advanced Project Management & Collaboration System

**Version:** 1.0 (Phase 1 Baseline)  
**Target Platform:** Windows Desktop Client (Java Swing) + Spring Boot Backend + MySQL 8 / SQLite Offline Cache  
**Target Java Version:** Java 21 LTS  

---

## 1. Purpose & Scope

Enterprise Kanban is a desktop-first, client-server project management and collaboration platform inspired by Jira, Trello, Asana, and ClickUp. It enables organizations, workspaces, teams, and individual contributors to plan projects, customize workflows, manage hierarchical tasks and dependencies, collaborate in real time, automate repetitive rules, track time, analyze productivity, and continue working seamlessly during intermittent network outages.

### 1.1 Architectural Boundary: Client vs. Server
- **Desktop Client (`kanban-client`)**: Java 21 + Swing + FlatLaf UI, local SQLite read cache and offline mutation queue, Command-pattern Undo/Redo engine, REST `HttpClient`, and STOMP WebSocket subscriber.
- **Backend Server (`kanban-server`)**: Spring Boot 3 REST & WebSocket server enforcing authentication, RBAC/resource authorization, workflow transitions, dependency DAG validation, automation execution, scheduled reminders, analytics aggregation, and MySQL 8 persistence.
- **Shared Contract (`kanban-common`)**: Shared DTO records, domain enums, error schemas, and WebSocket event payloads.

---

## 2. User Roles & Permission Matrix

The system defines **6 hierarchical roles** enforced strictly on the backend across **Organization → Workspace → Project → Board → Task** scopes:

| Role | Scope & Authority |
| :--- | :--- |
| **SUPER_ADMIN** | Global platform administration, organization provisioning, system health, DB backup/restore, global audit access. |
| **ORG_ADMIN** | Manages organization settings, teams, member invitations/removals, workspaces, and org-wide activity logs. |
| **PROJECT_MANAGER** | Creates/archives/duplicates projects, configures boards, custom workflows, WIP limits, automation rules, project members, dependency overrides, and exports. |
| **TEAM_LEADER** | Assigns/reassigns tasks, manages sprints/columns/labels, approves workflow transitions when required, monitors team workload and timesheets. |
| **DEVELOPER** | Creates/edits/moves tasks within permitted transitions, manages subtasks/checklists/comments/attachments, logs time, uses undo/redo and offline queue. |
| **VIEWER** | Read-only access to permitted boards, tasks, comments, analytics, and calendar/Gantt views; cannot mutate domain state. |

> **Security Rule**: Hiding UI controls in Swing is strictly UX convenience. Every REST endpoint and STOMP subscription validates JWT identity and hierarchical membership permissions on the server.

---

## 3. Functional Requirements

### FR-1: Authentication & Account Management
- **FR-1.1**: User registration with strong password validation and Argon2id/BCrypt hashing.
- **FR-1.2**: Login returning short-lived JWT access token + rotating opaque refresh token; failed-attempt throttling and temporary account lock.
- **FR-1.3**: Logout revoking active refresh tokens.
- **FR-1.4**: Password change (requiring current password) and Forgot-Password token reset flow (pluggable SMTP / dev-mode token dispatcher).
- **FR-1.5**: Profile editing and validated avatar upload.

### FR-2: Organizations, Workspaces & Projects
- **FR-2.1**: Multi-organization creation, settings, team management, member invitations (tokenized), and org-level activity history.
- **FR-2.2**: Multiple workspaces per organization, instant workspace switching, settings, archiving, and restoration.
- **FR-2.3**: Projects within workspaces with unique project key, deadlines, goals, manager assignment, progress percentage, templates, duplication, archive, and restore.

### FR-3: Kanban Boards & Custom Workflow Builder
- **FR-3.1**: Multiple boards per project, custom columns, task counters, WIP limits, templates, duplication, archive/restore.
- **FR-3.2**: Default workflow (`Backlog → To Do → In Progress → Code Review → Testing → Done`) plus admin-configurable custom workflows (custom statuses, colors, column order, allowed transitions, transition conditions, optional approval gate).
- **FR-3.3**: Drag-and-drop card movement verified server-side against allowed transitions, WIP limits, and dependency rules.

### FR-4: Advanced Task Management, Subtasks & Checklists
- **FR-4.1**: Tasks carry unique key (e.g., `KAN-104`), title, description, task type, priority (`CRITICAL`, `HIGH`, `MEDIUM`, `LOW`), status, start/due dates, estimated/actual hours, multiple assignees, watchers, labels, attachments, comments, recurring cron schedule, custom fields, audit timestamps/actors, and optimistic lock `version`.
- **FR-4.2**: Bulk update, bulk delete/archive, duplicate, restore.
- **FR-4.3**: Nested subtasks (bounded depth, cycle-free) and checklists/checklist items with automatic parent completion progress calculation.

### FR-5: Task Dependency Engine
- **FR-5.1**: Support `FINISH_TO_START`, `START_TO_START`, `FINISH_TO_FINISH`, and `START_TO_FINISH` dependencies.
- **FR-5.2**: Reject any dependency that introduces a cycle (DFS DAG check).
- **FR-5.3**: Identify blocking/blocked tasks visually and prevent completing blocked tasks unless an authorized `PROJECT_MANAGER`/`ORG_ADMIN` records an explicit override reason.

### FR-6: Collaboration, Notifications & Automation
- **FR-6.1**: Threaded comments, `@mentions`, watchers, team/project discussions, immutable activity & audit logs.
- **FR-6.2**: Real-time multi-client synchronization and online presence over STOMP WebSocket.
- **FR-6.3**: Notification engine (in-app notifications, preferences, mark read / mark all read) triggered by assignments, mentions, comments, approaching deadlines, and overdue schedules.
- **FR-6.4**: Configurable Automation Rule Engine (`IF trigger & conditions THEN actions`) with enable/disable, execution history, failure logging, and loop prevention (`maxDepth = 5`).

### FR-7: Views, Search, Time Tracking & Analytics
- **FR-7.1**: Synchronized views over shared task data: Kanban, List, Calendar (Day/Week/Month), Gantt Chart (timelines, durations, dependencies, milestones), Timeline, and Workload.
- **FR-7.2**: Server-side dynamic filtering (title, description, ID, assignee, project, labels, priority, status, date ranges), sorting, pagination, and saved filters.
- **FR-7.3**: Time tracking: live start/stop timer, manual entries, daily/weekly timesheets, estimated vs. actual comparison, overloaded member detection.
- **FR-7.4**: Real DB-backed Analytics Dashboard rendered with JFreeChart (KPIs, priority/status breakdowns, workload, completion trends, burndown charts, date-range filters).

### FR-8: Undo/Redo, Files, Exports & Offline Synchronization
- **FR-8.1**: Command-pattern Undo/Redo stack for task create, edit, move, assign, and archive/delete (within active session and subject to server version checks).
- **FR-8.2**: Secure attachments (extension + magic-byte validation, max size limit, UUID storage path, SHA-256 checksum), CSV import/export, Apache PDFBox reports, DB backup & restore.
- **FR-8.3**: Offline mode via client SQLite cache: offline read access for synced projects/boards/tasks and queued offline mutations (`UPDATE_TASK`, `MOVE_TASK`, `ADD_COMMENT`, `LOG_TIME`) with automatic reconnection sync and explicit `409 Conflict` resolution UI.

---

## 4. Non-Functional Requirements

| Category | Target Requirement |
| :--- | :--- |
| **UI Responsiveness** | Zero blocking I/O on Swing EDT; all HTTP/SQLite work runs asynchronously via `SwingWorker`. |
| **Concurrency** | Optimistic locking (`@Version`) on mutable entities; HTTP `409 Conflict` with conflict payload on stale updates. |
| **Security** | Argon2id/BCrypt password hashing; JWT + refresh token rotation; parameterized JPA queries; rate limiting on auth; secret-free logs. |
| **Performance** | Paginated task queries (`default page size = 50`), indexed foreign keys and filter columns, HikariCP connection pooling. |
| **Observability** | Structured SLF4J/Logback logs, `/actuator/health` & `/actuator/metrics`, diagnostic error tracking. |
| **Portability** | Runnable on Windows 10/11 with Java 21; packaged executable JAR / Windows installer via `jpackage`. |

---

## 5. Offline Synchronization Scope Matrix

| Operation | Offline Supported? | Conflict Strategy |
| :--- | :---: | :--- |
| Browse cached workspaces, projects, boards, tasks | Yes | Read from local SQLite snapshot |
| Edit task title/description/priority/dates | Yes (Queued) | Compare `baseVersion` vs server `version`; prompt user on `409` |
| Move task across board columns | Yes (Queued) | Re-validate workflow transition & WIP limit on sync |
| Add comment / log manual time entry | Yes (Queued) | Append-only; succeeds unless parent task deleted/archived |
| Create/edit workflows, permissions, delete project, upload binaries | No | Requires live server connection (graceful disabled message) |
