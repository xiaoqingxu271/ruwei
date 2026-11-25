package com.lc.aiphotoediting.health;

import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final StorageService storageService;
    private final StringRedisTemplate redis;

    public HealthController(JdbcTemplate jdbcTemplate, StorageService storageService,
                            StringRedisTemplate redis) {
        this.jdbcTemplate = jdbcTemplate;
        this.storageService = storageService;
        this.redis = redis;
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

        String storage;
        try {
            storageService.ensureBucket();
            storage = "ok";
        } catch (Exception exception) {
            storage = "error: " + exception.getClass().getSimpleName();
        }

        String redisStatus;
        try (var connection = redis.getConnectionFactory().getConnection()) {
            connection.ping();
            redisStatus = "ok";
        } catch (Exception exception) {
            redisStatus = "error: " + exception.getClass().getSimpleName();
        }

        return Map.of(
                "api", "ok",
                "database", database,
                "storage", storage,
                "redis", redisStatus);
    }
}
