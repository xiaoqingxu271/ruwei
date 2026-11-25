package com.lc.aiphotoediting.health;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;

    public HealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    public Map<String, String> health() {
        String database;
        try {
            jdbcTemplate.queryForObject("select 1", Integer.class);
            database = "ok";
        } catch (Exception exception) {
            database = "error: " + exception.getClass().getSimpleName();
        }
        return Map.of("api", "ok", "database", database);
    }
}
