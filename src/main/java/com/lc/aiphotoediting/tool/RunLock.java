package com.lc.aiphotoediting.tool;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 任务执行锁。锁值是每次获取时生成的随机 token：
 * 续期和释放都用 Lua 先比对 token，只操作自己持有的锁。
 * 执行期间由虚拟线程每 2 分钟续期，避免长任务超过 10 分钟 TTL 后被重复执行。
 */
@Component
public class RunLock {

    static final Duration TTL = Duration.ofMinutes(10);
    static final Duration RENEW_EVERY = Duration.ofMinutes(2);

    private static final Logger log = LoggerFactory.getLogger(RunLock.class);

    private static final RedisScript<Long> RENEW_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then "
                    + "return redis.call('expire', KEYS[1], ARGV[2]) else return 0 end",
            Long.class);

    private static final RedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then "
                    + "return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;
    private final Duration ttl;
    private final Duration renewEvery;

    @Autowired
    public RunLock(StringRedisTemplate redis) {
        this(redis, TTL, RENEW_EVERY);
    }

    RunLock(StringRedisTemplate redis, Duration ttl, Duration renewEvery) {
        this.redis = redis;
        this.ttl = ttl;
        this.renewEvery = renewEvery;
    }

    /**
     * 获取锁。返回空表示锁被其他执行者持有；Redis 不可用时降级为无锁执行
     * （与旧行为一致，避免任务因锁设施故障卡死）。
     */
    public Optional<Lease> acquire(String key) {
        String token = UUID.randomUUID().toString();
        try {
            Boolean acquired = redis.opsForValue().setIfAbsent(key, token, ttl);
            if (!Boolean.TRUE.equals(acquired)) {
                return Optional.empty();
            }
            return Optional.of(new Lease(key, token));
        } catch (RuntimeException exception) {
            log.warn("获取任务锁失败，继续执行：{}", key, exception);
            return Optional.of(new Lease(key, null));
        }
    }

    public class Lease implements AutoCloseable {

        private final String key;
        private final String token;
        private final AtomicBoolean closed = new AtomicBoolean();
        private final Thread heartbeat;

        private Lease(String key, String token) {
            this.key = key;
            this.token = token;
            this.heartbeat = token == null ? null
                    : Thread.ofVirtual().name("run-lock-" + key).start(this::keepAlive);
        }

        public boolean owned() {
            return token != null;
        }

        private void keepAlive() {
            while (!closed.get()) {
                try {
                    Thread.sleep(renewEvery.toMillis());
                } catch (InterruptedException exception) {
                    return;
                }
                if (closed.get()) {
                    return;
                }
                if (!renew(key, token)) {
                    return;
                }
            }
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            if (heartbeat != null) {
                heartbeat.interrupt();
            }
            release(key, token);
        }
    }

    private boolean renew(String key, String token) {
        try {
            Long result = redis.execute(
                    RENEW_SCRIPT, List.of(key), token, String.valueOf(ttl.toSeconds()));
            if (result == null || result == 0L) {
                log.warn("任务锁已不属于当前执行者，停止续期：{}", key);
                return false;
            }
            return true;
        } catch (RuntimeException exception) {
            // 临时故障继续重试；下一次续期成功即可恢复
            log.warn("续期任务锁失败：{}", key, exception);
            return true;
        }
    }

    private void release(String key, String token) {
        if (token == null) {
            return;
        }
        try {
            redis.execute(RELEASE_SCRIPT, List.of(key), token);
        } catch (RuntimeException exception) {
            log.warn("释放任务锁失败：{}", key, exception);
        }
    }
}
