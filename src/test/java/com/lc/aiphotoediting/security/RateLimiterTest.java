package com.lc.aiphotoediting.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimiterTest {

    @Mock
    private StringRedisTemplate redis;

    private RateLimiter limiter;

    @BeforeEach
    void setUp() {
        limiter = new RateLimiter(redis);
    }

    @Test
    void allowsRequestsUpToTheLimit() {
        when(redis.execute(any(RedisScript.class), eq(List.of("rate:test")),
                any(Object[].class))).thenReturn(3L);

        assertThat(limiter.tryAcquire("rate:test", 5, Duration.ofMinutes(1))).isTrue();
    }

    @Test
    void rejectsRequestsOverTheLimit() {
        when(redis.execute(any(RedisScript.class), eq(List.of("rate:test")),
                any(Object[].class))).thenReturn(6L);

        assertThat(limiter.tryAcquire("rate:test", 5, Duration.ofMinutes(1))).isFalse();
    }

    @Test
    void failsOpenWhenRedisIsUnavailable() {
        when(redis.execute(any(RedisScript.class), eq(List.of("rate:test")),
                any(Object[].class))).thenThrow(new IllegalStateException("redis down"));

        assertThat(limiter.tryAcquire("rate:test", 5, Duration.ofMinutes(1))).isTrue();
    }

    @Test
    void aDisabledLimitNeverTouchesRedis() {
        assertThat(limiter.tryAcquire("rate:test", 0, Duration.ofMinutes(1))).isTrue();

        verifyNoInteractions(redis);
    }
}
