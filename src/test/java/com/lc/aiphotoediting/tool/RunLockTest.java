package com.lc.aiphotoediting.tool;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RunLockTest {

    private static final String KEY = "lock:run:test";
    private static final Duration TTL = Duration.ofSeconds(5);

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private ValueOperations<String, String> values;

    private RunLock lock;

    @BeforeEach
    void setUp() {
        lock = new RunLock(redis, TTL, Duration.ofMillis(50));
    }

    @Test
    void returnsEmptyWhenAnotherWorkerHoldsTheLock() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(KEY), anyString(), eq(TTL))).thenReturn(false);

        assertThat(lock.acquire(KEY)).isEmpty();
    }

    @Test
    void renewsWhileHeldAndReleasesOnlyItsOwnToken() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(KEY), anyString(), eq(TTL))).thenReturn(true);
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenReturn(1L);

        RunLock.Lease lease = lock.acquire(KEY).orElseThrow();

        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(values).setIfAbsent(eq(KEY), token.capture(), eq(TTL));

        verify(redis, timeout(1_000).atLeastOnce()).execute(
                scriptContaining("expire"),
                eq(List.of(KEY)),
                eq(token.getValue()),
                eq("5"));

        lease.close();

        verify(redis).execute(
                scriptContaining("del"),
                eq(List.of(KEY)),
                eq(token.getValue()));
    }

    @Test
    void keepsRunningWithoutLockWhenRedisIsUnavailable() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(KEY), anyString(), eq(TTL)))
                .thenThrow(new IllegalStateException("redis down"));

        RunLock.Lease lease = lock.acquire(KEY).orElseThrow();

        assertThat(lease.owned()).isFalse();
        lease.close();

        verify(redis, never()).execute(any(RedisScript.class), anyList(), any(Object[].class));
    }

    private static RedisScript<Long> scriptContaining(String needle) {
        return argThat(script -> script != null
                && script.getScriptAsString().contains(needle));
    }
}
