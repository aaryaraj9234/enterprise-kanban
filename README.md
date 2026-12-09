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
| 5–30 | Core Implementation, Testing & Packaging | Pending |

## Quick Build
```powershell
.\mvnw.cmd test
```
