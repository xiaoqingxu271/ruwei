package com.lc.aiphotoediting.health;

import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    /**
     * 探针无需登录，且每次都会访问数据库、MinIO 与 Redis；缓存 30 秒，
     * 避免匿名请求把下游探活放大成压力。编排探活走 /actuator/health。
     */
    private static final Duration CACHE_TTL = Duration.ofSeconds(30);

    private final JdbcTemplate jdbcTemplate;
    private final StorageService storageService;
    private final StringRedisTemplate redis;

    private volatile Snapshot snapshot;

    public HealthController(JdbcTemplate jdbcTemplate, StorageService storageService,
                            StringRedisTemplate redis) {
        this.jdbcTemplate = jdbcTemplate;
        this.storageService = storageService;
        this.redis = redis;
    }

    @GetMapping
    public Map<String, String> health() {
        Snapshot current = snapshot;
        if (current != null && isFresh(current)) {
            return current.body();
        }
        synchronized (this) {
            current = snapshot;
            if (current != null && isFresh(current)) {
                return current.body();
            }
            Snapshot fresh = new Snapshot(probe(), Instant.now());
            snapshot = fresh;
            return fresh.body();
        }
    }

    private static boolean isFresh(Snapshot snapshot) {
        return Duration.between(snapshot.checkedAt(), Instant.now()).compareTo(CACHE_TTL) < 0;
    }

    private Map<String, String> probe() {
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

    private record Snapshot(Map<String, String> body, Instant checkedAt) {
    }
}
