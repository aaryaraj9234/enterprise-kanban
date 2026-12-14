# Enterprise Kanban – Web Project Management & Collaboration Platform

A web-first, full-stack project management and collaboration platform built with **Java 21**, **Spring Boot**, **MySQL 8**, and a **Vanilla HTML/CSS/JS SPA** served directly from `kanban-server` (`http://localhost:8080`).

## Modules
- `kanban-common` — Shared DTO records, domain enums, error payloads, and STOMP event envelopes
- `kanban-server` — Spring Boot REST & WebSocket backend + static HTML/CSS/JS web application (JWT security, RBAC/ABAC, Flyway, MySQL 8, Workflow/Dependency/Automation/Analytics/Recurring engines)

## Documentation
- [Software Requirements Specification](docs/SRS.md)
- [System Architecture](docs/ARCHITECTURE.md)
- [Database Architecture & ER Design](docs/DATABASE.md)
- [UML & Architecture Diagrams](docs/UML_DIAGRAMS.md)

## Quick Build & Run
```powershell
# Run full test suite across kanban-common and kanban-server
.\mvnw.cmd -B test

# Package server JAR with embedded web frontend
.\mvnw.cmd -B clean package

# Start MySQL 8 + Enterprise Kanban web server via Docker Compose
docker compose up -d --build

# Or run the packaged web platform directly (then open http://localhost:8080)
java -jar .\kanban-server\target\kanban-server-0.1.0-SNAPSHOT.jar
```
