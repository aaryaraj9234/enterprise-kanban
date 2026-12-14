# Enterprise Kanban – Advanced Project Management & Collaboration System

A desktop-first, client-server project management and collaboration platform built with **Java 21**, **Java Swing (FlatLaf + custom components)**, **Spring Boot 3**, **MySQL 8**, and **SQLite** (client offline cache & sync).

## Modules (Planned)
- `kanban-common` — Shared DTO records, domain enums, error payloads, and STOMP event envelopes
- `kanban-server` — Spring Boot 3 REST & WebSocket server (JWT/Argon2id security, RBAC/ABAC, Flyway, MySQL 8, Workflow/Dependency/Automation/Analytics engines)
- `kanban-client` — Java Swing desktop client (Kanban/List/Calendar/Gantt/Workload views, DnD, Command Undo/Redo, JFreeChart analytics, SQLite offline sync)

## Documentation
- [Software Requirements Specification](docs/SRS.md)
- [System Architecture](docs/ARCHITECTURE.md)
- [Database Architecture & ER Design](docs/DATABASE.md)
- [UML & Architecture Diagrams](docs/UML_DIAGRAMS.md)

## Development Phase Tracker
| Phase | Title | Status |
| :---: | :--- | :--- |
| 1 | Requirement Analysis and Architecture | Completed |
| 2 | Maven Multi-Module Setup | Completed |
| 3 | Database Architecture | Completed |
| 4 | Database Connectivity and Migrations | Completed |
| 5 | JWT Authentication, User Profiles & Swing AuthFrame | Completed |
| 6 | Multi-Tenant Orgs, Workspaces, Projects, Invitations & RBAC | Completed |
| 7 | Custom Workflows, Kanban Boards, WIP Limits & BoardViewPanel | Completed |
| 8 | Tasks, Subtasks, Checklists, Labels & Live Task Cards | Completed |
| 9 | TaskDependencyEngine (DFS Cycle Check & Overrides) | Completed |
| 10 | Threaded Comments, @Mentions, Attachment Vault & Notifications | Completed |
| 11 | Time Tracking, AutomationEngine, Search & Saved Filters | Completed |
| 12 | Analytics, CSV/PDF Exports, STOMP Events, Offline Sync & Undo/Redo | Completed |
| 13 | Deadline Scheduler, List/Timeline/Analytics/Notification Swing Views | Completed |
| 14 | Calendar & Workload Views, TaskDetailDialog & Board Drag-and-Drop | Completed |
| 15 | Saved Filters UI, STOMP Live Sync Client & `jpackage` Packaging | Completed |
| 16 | Subtasks, Checklists, Multipart Attachments & Automation Rules UI | Completed |
| 17 | Profile/Avatar Settings, Workflow Builder & Offline Sync Conflicts UI | Completed |
| 18 | Organization Members/Teams/Invitations/Audit & Project Labels UI | Completed |
| 19 | Multi-Select Bulk Task Actions, Live STOMP Integration & Docker Compose | Completed |
| 20 | Dependency Manager Overrides, Comment Reply/Edit/Delete & Analytics Date Filter | Completed |
| 21 | Auto Offline Mutation Queueing, Task Label Assignment & GitHub Actions CI | Completed |
| 22 | Project Settings/Members, Rich Task Form, Column Reorder & Health Badge | Completed |
| 23 | Task Assignees/Watchers Pickers, Workspace Settings & 2x2 Analytics Charts | Completed |
| 24 | CSV Task Import, Dynamic Date/Archived Filters & Calendar Day/Week/Month Views | Completed |
| 25 | Notification Preferences UI, Task Recurrence/Custom Fields Editor & Shortcuts | Completed |
| 26 | Recurring Task Scheduler, STOMP Project Presence & JSON Snapshot Backup | Completed |
| 27 | Project JSON Backup Restore & Template Project Cloning UX | Completed |
| 28 | Board Workflow/Template Creation Form & Archived Boards Toggle | Completed |
| 29 | Add Board Column, Column Rename/WIP Dialog & WIP Saturation Alert | Completed |
| 30 | Gantt Dependency Arrows, Milestone Diamonds & Click-to-Inspect | Completed |
| 31 | Workflow Transition Condition Builder & Rule Visibility | Completed |
| 32 | Guided Automation Rule Presets, JSON Validation & Rule Inspector | Completed |
| 33 | Complete Offline SQLite Read Fallback (Workspaces, Projects & Boards) | Completed |

## Quick Build & Run
```powershell
# Run full test suite across kanban-common, kanban-server, and kanban-client
.\mvnw.cmd -B test

# Package server & runnable client JAR (+ runtime libs in kanban-client\target\lib)
.\mvnw.cmd -B -DskipTests package

# Run backend server (MySQL 8 configured via environment / application.yml)
java -jar .\kanban-server\target\kanban-server-0.1.0-SNAPSHOT.jar

# Run desktop Swing client
java -jar .\kanban-client\target\kanban-client-0.1.0-SNAPSHOT.jar

# Package Windows desktop bundle via Java 21 jpackage
.\scripts\package-client.ps1 -PackageType app-image

# Start MySQL 8 + Spring Boot backend via Docker Compose
docker compose up -d --build
```
