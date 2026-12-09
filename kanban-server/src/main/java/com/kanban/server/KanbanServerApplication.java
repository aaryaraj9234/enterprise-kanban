package com.kanban.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for the Enterprise Kanban Spring Boot backend server.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class KanbanServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(KanbanServerApplication.class, args);
    }
}
