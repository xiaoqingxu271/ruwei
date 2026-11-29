package com.lc.aiphotoediting.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实 Redis 上验证计数与过期：窗口内超过上限后拒绝，不同键互不影响。
 */
@SpringBootTest
@ActiveProfiles("test")
class RateLimiterRedisTest {

    @Autowired
    private RateLimiter limiter;

    @Autowired
    private StringRedisTemplate redis;

    @Test
    void rejectsAfterTheLimitWithinTheWindow() {
        String key = "rate:test:" + UUID.randomUUID();
        try {
            assertThat(limiter.tryAcquire(key, 2, Duration.ofMinutes(1))).isTrue();
            assertThat(limiter.tryAcquire(key, 2, Duration.ofMinutes(1))).isTrue();
            assertThat(limiter.tryAcquire(key, 2, Duration.ofMinutes(1))).isFalse();
            assertThat(redis.getExpire(key)).isPositive();
        } finally {
            redis.delete(key);
        }
    }

    @Test
    void separateKeysHaveIndependentBudgets() {
        String first = "rate:test:" + UUID.randomUUID();
        String second = "rate:test:" + UUID.randomUUID();
        try {
            assertThat(limiter.tryAcquire(first, 1, Duration.ofMinutes(1))).isTrue();
            assertThat(limiter.tryAcquire(first, 1, Duration.ofMinutes(1))).isFalse();
            assertThat(limiter.tryAcquire(second, 1, Duration.ofMinutes(1))).isTrue();
        } finally {
            redis.delete(first);
            redis.delete(second);
        }
    }
}
