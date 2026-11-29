package com.lc.aiphotoediting.health;

import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * 对象存储健康检查。测试 profile 通过 management.health.storage.enabled=false 关闭，
 * 避免测试依赖本机 MinIO。
 */
@Component
@ConditionalOnProperty(name = "management.health.storage.enabled",
        havingValue = "true", matchIfMissing = true)
public class StorageHealthIndicator implements HealthIndicator {

    private final StorageService storage;

    public StorageHealthIndicator(StorageService storage) {
        this.storage = storage;
    }

    @Override
    public Health health() {
        try {
            storage.ensureBucket();
            return Health.up().build();
        } catch (RuntimeException exception) {
            return Health.down().withException(exception).build();
        }
    }
}
