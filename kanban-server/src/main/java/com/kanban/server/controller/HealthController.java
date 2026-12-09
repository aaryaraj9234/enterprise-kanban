package com.kanban.server.controller;

import com.kanban.common.dto.HealthStatusDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Lightweight API health endpoint used by desktop clients for connectivity detection.
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final String applicationName;
    private final String applicationVersion;

    public HealthController(
            @Value("${spring.application.name:enterprise-kanban-server}") String applicationName,
            @Value("${kanban.app.version:0.1.0-SNAPSHOT}") String applicationVersion
    ) {
        this.applicationName = applicationName;
        this.applicationVersion = applicationVersion;
    }

    @GetMapping
    public ResponseEntity<HealthStatusDto> health() {
        return ResponseEntity.ok(new HealthStatusDto(
                applicationName,
                "UP",
                applicationVersion,
                Instant.now()
        ));
    }
}
