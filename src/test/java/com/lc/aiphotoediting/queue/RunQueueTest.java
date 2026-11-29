package com.lc.aiphotoediting.queue;

import com.lc.aiphotoediting.config.QueueProperties;
import com.lc.aiphotoediting.run.RunMetrics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RunQueueTest {

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private StreamOperations<String, Object, Object> streams;

    @Mock
    private RunMetrics metrics;

    @Test
    void trimsTheStreamApproximatelyOnEveryEnqueue() {
        QueueProperties properties = new QueueProperties(
                true, true, "runs", "workers", "test-worker", 2000, 4096);
        UUID runId = UUID.randomUUID();
        when(redis.opsForStream()).thenReturn(streams);

        new RunQueue(redis, properties, metrics).enqueue(runId);

        ArgumentCaptor<XAddOptions> options = ArgumentCaptor.forClass(XAddOptions.class);
        verify(streams).add(eq("runs"),
                eq(Map.of("run_id", runId.toString())), options.capture());
        assertThat(options.getValue().getMaxlen()).isEqualTo(4096);
        assertThat(options.getValue().isApproximateTrimming()).isTrue();
        verify(metrics).enqueued();
    }

    @Test
    void fallsBackToTheDefaultLengthWhenUnset() {
        QueueProperties properties = new QueueProperties(
                true, true, "runs", "workers", "test-worker", 2000, 0);

        assertThat(properties.resolvedMaxLength()).isEqualTo(10_000);
    }
}
