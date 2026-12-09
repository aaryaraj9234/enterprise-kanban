package com.kanban.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the Enterprise Kanban Spring Boot backend server.
 */
@SpringBootApplication
public class KanbanServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(KanbanServerApplication.class, args);
    }
}
