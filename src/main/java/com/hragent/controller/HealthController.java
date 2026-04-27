package com.hragent.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lightweight health endpoint that verifies app startup and DB connectivity.
 * Railway hits /actuator/health for container health checks; this endpoint
 * is for a human-readable sanity check after deployment.
 */
@RestController
@RequestMapping("/api/health")
@RequiredArgsConstructor
public class HealthController {

    private final JdbcTemplate jdbcTemplate;

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("app", "ArshezAI HR Agent");
        body.put("timestamp", Instant.now().toString());

        try {
            String version = jdbcTemplate.queryForObject(
                    "SELECT value FROM app_info WHERE key_name = 'version'",
                    String.class
            );
            body.put("db", "UP");
            body.put("schema_version", version);
        } catch (Exception e) {
            body.put("db", "DOWN");
            body.put("db_error", e.getMessage());
            return ResponseEntity.status(503).body(body);
        }

        return ResponseEntity.ok(body);
    }
}
