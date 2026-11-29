package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.config.QueueProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RunMetricsTest {

    private final ToolRunRepository runs = mock(ToolRunRepository.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final QueueProperties properties =
            new QueueProperties(true, false, "runs", "workers", "test", 1000, 10_000);

    @Test
    void recordsFinishedCountAndDuration() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        RunMetrics metrics = new RunMetrics(registry, runs, redis, properties);

        ToolRun run = new ToolRun(UUID.randomUUID(), null, "remove_background", Map.of());
        run.start(Instant.now().minusSeconds(3));
        run.succeed(Map.of(), Instant.now());

        metrics.started(run);
        metrics.finished(run);

        assertThat(registry.get("retouch.runs.started")
                .tag("tool", "remove_background").counter().count()).isEqualTo(1);
        assertThat(registry.get("retouch.runs.finished")
                .tag("outcome", "succeeded").counter().count()).isEqualTo(1);
        assertThat(registry.get("retouch.runs.duration")
                .tag("tool", "remove_background").timer().count()).isEqualTo(1);
    }

    @Test
    void pendingGaugeDegradesToNaNInsteadOfFailingScrape() {
        when(redis.opsForStream()).thenThrow(new IllegalStateException("redis down"));
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        new RunMetrics(registry, runs, redis, properties);

        assertThat(registry.get("retouch.queue.pending").gauge().value()).isNaN();
    }
}
