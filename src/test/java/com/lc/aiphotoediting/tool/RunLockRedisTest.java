package com.lc.aiphotoediting.tool;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实 Redis 上验证 Lua 条件释放：模拟锁过期后被别人重新获取，旧租约关闭不能删掉新锁。
 */
@SpringBootTest
@ActiveProfiles("test")
class RunLockRedisTest {

    @Autowired
    private StringRedisTemplate redis;

    @Test
    void secondOwnerIsRejectedAndForeignLockIsNotDeleted() {
        RunLock lock = new RunLock(redis, Duration.ofSeconds(30), Duration.ofMinutes(1));
        String key = "lock:test:" + UUID.randomUUID();

        RunLock.Lease lease = lock.acquire(key).orElseThrow();
        try {
            assertThat(lease.owned()).isTrue();
            assertThat(lock.acquire(key)).isEmpty();

            // 模拟当前租约已过期并被另一个执行者重新获取
            redis.opsForValue().set(key, "another-owner");
            lease.close();

            assertThat(redis.opsForValue().get(key)).isEqualTo("another-owner");
        } finally {
            redis.delete(key);
        }
    }
}
