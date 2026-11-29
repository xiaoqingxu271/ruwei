package com.lc.aiphotoediting.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * 基于 Redis 的固定窗口计数。INCR 与首次 PEXPIRE 在同一段 Lua 里完成，
 * 避免进程中断后留下没有过期时间的计数键。
 *
 * <p>Redis 不可用时放行并记录警告：限流是防滥用手段，不应因为计数设施故障
 * 让登录或已提交的任务全部失败。</p>
 */
@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    private static final RedisScript<Long> ACQUIRE_SCRIPT = new DefaultRedisScript<>(
            "local count = redis.call('incr', KEYS[1]) "
                    + "if count == 1 then redis.call('pexpire', KEYS[1], ARGV[1]) end "
                    + "return count",
            Long.class);

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * @param limit 窗口内允许的次数；小于等于 0 表示不限制
     */
    public boolean tryAcquire(String key, int limit, Duration window) {
        if (limit <= 0) {
            return true;
        }
        try {
            Long count = redis.execute(ACQUIRE_SCRIPT, List.of(key),
                    String.valueOf(window.toMillis()));
            return count == null || count <= limit;
        } catch (RuntimeException exception) {
            log.warn("限流计数失败，放行请求 key={}", key, exception);
            return true;
        }
    }
}
