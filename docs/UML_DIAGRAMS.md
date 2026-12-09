# UML & Architecture Diagrams
## Enterprise Kanban – Phase 1 Design Baseline

---

## 1. Use Case Diagram

```mermaid
flowchart TB
    Admin(["Organization / Project Admin"])
    Leader(["Team Leader"])
    Dev(["Developer"])
    Viewer(["Viewer"])

    subgraph Platform["Enterprise Kanban Platform"]
        UC1["Manage Organizations & Workspaces"]
        UC2["Configure Custom Workflows & Automations"]
        UC3["Manage Projects, Boards & WIP Limits"]
        UC4["Create, Edit, Move & Link Tasks"]
        UC5["Manage Subtasks, Checklists & Time Logs"]
        UC6["Collaborate via Comments, Mentions & Live Sync"]
        UC7["View Kanban, List, Calendar, Gantt & Analytics"]
        UC8["Export CSV/PDF & Work Offline with Sync"]
    end

    Admin --> UC1
    Admin --> UC2
    Admin --> UC3
    Leader --> UC3
    Leader --> UC4
    Leader --> UC7
    Dev --> UC4
    Dev --> UC5
    Dev --> UC6
    Dev --> UC7
    Dev --> UC8
    Viewer --> UC7
```

---

## 2. Component Diagram

```mermaid
flowchart TB
    subgraph ClientApp["kanban-client.jar"]
        UI["Swing Views & Custom Components"]
        DND["Kanban DnD Engine"]
        CMD["Undo/Redo CommandManager"]
        RESTC["REST ApiClient"]
        WSC["STOMP WebSocket Client"]
        SQLC["SQLite Offline Cache & SyncManager"]
        UI --> DND
        UI --> CMD
        UI --> RESTC
        UI --> SQLC
        CMD --> RESTC
        SQLC --> RESTC
    end

    subgraph Common["kanban-common.jar"]
        DTO["DTO Records, Enums & Event Envelopes"]
    end

    subgraph ServerApp["kanban-server.jar"]
        SEC["JWT + RateLimit + PermissionEvaluator"]
        API["REST Controllers + STOMP Broker"]
        ENG["Workflow, Dependency & Automation Engines"]
        REP["Spring Data JPA + Flyway"]
        EXP["PDFBox, Commons CSV, File Vault, Backup"]
        SEC --> API --> ENG --> REP
        ENG --> EXP
    end

    RESTC --> SEC
    WSC --> SEC
    ClientApp -.-> Common
    ServerApp -.-> Common
```

---

## 3. Sequence Diagram: Real-Time Task Move with Optimistic Locking

```mermaid
sequenceDiagram
    actor UserA as Developer A (Swing UI)
    participant CtrlA as BoardController (Client)
    participant API as TaskController (Server)
    participant WF as WorkflowEngine
    participant DEP as DependencyEngine
    participant DB as MySQL 8
    participant WS as STOMP Broker
    actor UserB as Developer B (Swing UI)

    UserA->>CtrlA: Drag Task #42 (v3) -> "Done"
    CtrlA->>API: PATCH /api/v1/tasks/42/move (targetColumn, version=3)
    API->>WF: validateTransition(from, to, boardColumn)
    WF->>WF: Check WIP limit & allowed transition
    API->>DEP: checkCompletionConstraints(task42)
    DEP-->>API: Predecessors finished (OK)
    API->>DB: UPDATE tasks SET status=DONE, version=4 WHERE id=42 AND version=3
    DB-->>API: 1 row updated
    API->>WS: Publish TASK_MOVED (v4) to /topic/boards/{boardId}
    API-->>CtrlA: 200 OK (TaskDto v4)
    WS-->>UserB: STOMP TASK_MOVED (v4) -> SwingUtilities.invokeLater(refresh)
```

---

## 4. Deployment Diagram (Windows Target)

```mermaid
flowchart LR
    subgraph Workstation["Windows 10/11 User Machine"]
        Client["EnterpriseKanban.exe / kanban-client.jar\n(Java 21 JRE + Swing + FlatLaf)"]
        LocalDB[("SQLite cache.db\n(%LOCALAPPDATA%)")]
        Client <--> LocalDB
    end

    subgraph ServerHost["Application Server (Localhost / LAN / Cloud)"]
        Spring["kanban-server.jar\n(Spring Boot 3 + Embedded Tomcat, :8080)"]
        Vault["Attachment & Backup Storage\n(KANBAN_STORAGE_DIR)"]
        MySQL[("MySQL 8.0 Server\n(:3306, HikariCP + Flyway)")]
        Spring <--> MySQL
        Spring <--> Vault
    end

    Client <-->|"HTTP/REST + WebSocket/STOMP"| Spring
```
