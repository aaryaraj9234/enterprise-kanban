# System Architecture Document
## Enterprise Kanban – Advanced Project Management & Collaboration Platform

**Phase:** 1 (Baseline Architecture)  
**Module Layout:** `enterprise-kanban` (`kanban-common`, `kanban-server`, `kanban-client`)

---

## 1. High-Level Architecture

Enterprise Kanban follows a **Client-Server Layered Architecture** where the **Spring Boot Server** acts as the single source of truth for multi-user collaboration, security enforcement, workflow validation, automation, and persistence, while the **Java Swing Desktop Client** delivers a responsive native UI backed by a local SQLite cache for offline resilience.

```mermaid
flowchart LR
    subgraph Client["kanban-client (Java 21 + Swing + FlatLaf)"]
        Views["Swing Views\n(Kanban, List, Gantt, Calendar, Analytics)"]
        Ctrl["Client Controllers\n(SwingWorker Orchestration)"]
        Cmd["CommandManager\n(Undo / Redo Stack)"]
        Api["ApiClient & StompClient\n(HttpClient + WebSocket)"]
        Cache["LocalCache & SyncManager\n(SQLite Offline Store)"]
        Views --> Ctrl
        Ctrl --> Cmd
        Ctrl --> Api
        Ctrl --> Cache
        Cmd --> Api
        Cache <--> Api
    end

    subgraph Server["kanban-server (Spring Boot 3 + Java 21)"]
        Sec["Security Filter Chain\n(JWT + RateLimiter + RBAC)"]
        Web["REST Controllers & STOMP Broker"]
        Svc["Business Services & Engines\n(Workflow, Dependency, Automation, Analytics)"]
        Repo["Spring Data JPA & Flyway"]
        Sec --> Web --> Svc --> Repo
    end

    subgraph Storage["Persistence & Files"]
        DB[("MySQL 8\n(Primary DB)")]
        Vault["Sandboxed File Vault\n(Attachments & Backups)"]
    end

    Api <-->|"HTTPS / REST + WSS / STOMP"| Sec
    Repo <--> DB
    Svc <--> Vault
```

---

## 2. Module Responsibilities

### 2.1 `kanban-common`
- Immutable Java 21 `record` DTOs for requests/responses (`TaskDto`, `BoardDto`, `WorkflowTransitionDto`, `AnalyticsOverviewDto`, `ApiError`, `SyncOperationDto`).
- Shared domain enums (`Role`, `TaskPriority`, `DependencyType`, `AutomationTriggerType`, `NotificationType`, `SyncStatus`).
- Shared WebSocket event envelope (`DomainEventEnvelope`).

### 2.2 `kanban-server`
1. **Controller & WebSocket Layer**: Validates inputs via Jakarta Bean Validation, maps HTTP requests, publishes STOMP events—contains **zero business logic**.
2. **Security Layer**:
   - Stateless `JwtAuthenticationFilter` + `JwtTokenProvider`.
   - `KanbanPermissionEvaluator` checking hierarchical membership (`Organization` → `Workspace` → `Project` → `Board` → `Task`).
   - Bucket4j rate-limiting filter on authentication and bulk endpoints.
3. **Service & Domain Engine Layer**:
   - `WorkflowEngine`: Validates allowed transitions, approval requirements, and WIP limits.
   - `DependencyEngine`: Performs DFS cycle detection on task dependency graphs and enforces completion constraints.
   - `AutomationEngine`: Event/schedule-driven rule evaluator with execution depth & rule-visit cycle protection.
   - `NotificationEngine`: Persists notifications and pushes live alerts over `/user/queue/notifications`.
   - `ExportService` & `BackupService`: Secure attachment vault, Apache Commons CSV, Apache PDFBox reports, DB backup/restore.
4. **Repository & Migration Layer**:
   - Spring Data JPA repositories + `JpaSpecificationExecutor` for dynamic server-side search/filtering.
   - Flyway versioned SQL migrations (`V1__...` onward).

### 2.3 `kanban-client`
1. **View & Custom Component Layer**:
   - `MainFrame` with persistent collapsible sidebar, workspace/project switcher, global search, notification drawer, and `CardLayout` view switcher.
   - Custom Swing components (`TaskCardPanel`, `BoardColumnPanel`, `GanttCanvasPanel`, `CalendarGridPanel`, `WorkloadMatrixPanel`) using `Graphics2D` and `FlatLaf` theme tokens.
2. **Controller & Threading Layer**:
   - Strictly ensures **no HTTP or SQLite I/O runs on the Swing EDT**.
   - Every remote/local operation runs via `SwingWorker` with loading states, cancellation safety, and error banners.
3. **Command (Undo/Redo) Layer**:
   - Encapsulates reversible task actions (`CreateTaskCommand`, `UpdateTaskCommand`, `MoveTaskCommand`, `DeleteTaskCommand`, `AssignTaskCommand`) in bounded `CommandManager` history.
4. **Local Cache & Sync Layer**:
   - SQLite database stored in user app directory (`%LOCALAPPDATA%\EnterpriseKanban\cache.db`).
   - Periodic connectivity probe (`ConnectivityMonitor`) + FIFO offline mutation queue (`SyncManager`) handling optimistic lock `409 Conflict` resolution.

---

## 3. Design Patterns & Rationale

| Pattern | Where Applied | Rationale |
| :--- | :--- | :--- |
| **MVC + Layered** | Client (`View`/`Controller`/`ApiClient`) & Server (`Controller`/`Service`/`Repository`) | Enforces separation of concerns and testability without UI/DB coupling. |
| **DTO** | `kanban-common` records | Prevents JPA entity leakage, lazy-loading bugs, and over-posting vulnerabilities. |
| **Repository** | Spring Data JPA + Client SQLite DAO | Abstracts persistence queries and enables `@DataJpaTest` and mock unit testing. |
| **Command** | `kanban-client` `CommandManager` | Enables reversible Undo/Redo with encapsulated execute/undo state snapshots. |
| **Observer** | Spring `ApplicationEventPublisher` + WebSocket STOMP + Client EventBus | Decouples task mutations from automation rules, audit logging, notifications, and live UI refreshes. |
| **Strategy** | Task sorting/filtering strategies, Analytics chart builders, Export formats (CSV/PDF) | Allows adding new sorts, charts, or export formats without modifying orchestrators. |
| **Factory** | `TaskFactory` (Standard, Bug, Milestone, Recurring) & `ChartFactory` | Centralizes type-specific defaults and validation rules. |
| **Builder** | `TaskCreateRequest.Builder` / `Task.Builder` / `AutomationRule.Builder` | Cleanly constructs complex objects with many optional attributes. |
| **Singleton** | `ClientConfig`, `ThemeManager`, Spring `@Service` beans | Ensures single source of theme/configuration state without scattered globals. |

---

## 4. Concurrency, Threading & Real-Time Flow

### 4.1 Optimistic Locking & Real-Time Collaboration
1. Client A and Client B both load `Task #42 (version = 3)`.
2. Client A moves `Task #42` to `In Progress` → Server verifies workflow transition + WIP limit, increments `version` to `4`, commits to MySQL, and broadcasts `TASK_MOVED (version = 4)` on `/topic/boards/{boardId}`.
3. If Client B edits `Task #42` with stale `version = 3` before processing the WebSocket update, Hibernate throws `ObjectOptimisticLockingFailureException` → `GlobalExceptionHandler` returns `HTTP 409 Conflict` with the latest server snapshot so Client B can review and resolve the conflict safely.

### 4.2 Swing Threading Contract
- **EDT Only**: Component creation, model updates (`DefaultListModel`, `TableModel`), `repaint()`, and dialog display.
- **Background Workers**: `SwingWorker<T, Void>` executes `ApiClient` HTTP calls and SQLite `LocalCacheService` reads/writes; `done()` safely updates Swing UI on EDT.
- **WebSocket Listener Thread**: Parses incoming STOMP JSON on background thread and dispatches UI state updates via `SwingUtilities.invokeLater(...)`.
