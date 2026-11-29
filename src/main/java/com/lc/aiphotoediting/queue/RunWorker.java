package com.lc.aiphotoediting.queue;

import com.lc.aiphotoediting.config.QueueProperties;
import com.lc.aiphotoediting.tool.ToolRunExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Redis Streams 消费者组。消息就是 run id，处理前由 {@link ToolRunExecutor} 按库里的状态做幂等。
 */
@Component
public class RunWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(RunWorker.class);
    private static final Duration RECLAIM_AFTER = Duration.ofSeconds(60);
    private static final long RECLAIM_INTERVAL_MS = 60_000;

    private final StringRedisTemplate redis;
    private final QueueProperties properties;
    private final ToolRunExecutor executor;

    private volatile boolean running;
    private volatile long lastReclaim;
    private Thread thread;

    public RunWorker(StringRedisTemplate redis, QueueProperties properties, ToolRunExecutor executor) {
        this.redis = redis;
        this.properties = properties;
        this.executor = executor;
    }

    @Override
    public void start() {
        if (!properties.enabled() || running) {
            return;
        }
        running = true;
        thread = Thread.ofVirtual()
                .name("run-worker-" + properties.resolvedConsumer())
                .start(this::loop);
        log.info("任务消费者已启动 stream={} group={} consumer={}",
                properties.resolvedStream(), properties.resolvedGroup(), properties.resolvedConsumer());
    }

    @Override
    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void loop() {
        boolean groupReady = false;
        while (running) {
            try {
                if (!groupReady) {
                    groupReady = ensureGroup();
                }
                reclaimStale();
                List<MapRecord<String, Object, Object>> records = read();
                if (records != null) {
                    records.forEach(this::handle);
                }
            } catch (DataAccessException exception) {
                if (!running) {
                    break;
                }
                log.warn("Redis 队列暂不可用，稍后重试：{}", exception.getMostSpecificCause().getMessage(), exception);
                groupReady = false;
                pause(2_000);
            } catch (RuntimeException exception) {
                if (!running) {
                    break;
                }
                log.error("任务消费异常", exception);
                pause(1_000);
            }
        }
    }

    private boolean ensureGroup() {
        try {
            // MKSTREAM：流不存在时一并创建，否则 XGROUP CREATE 会报「key 不存在」
            redis.execute((RedisCallback<String>) connection -> connection.streamCommands().xGroupCreate(
                    properties.resolvedStream().getBytes(StandardCharsets.UTF_8),
                    properties.resolvedGroup(),
                    ReadOffset.latest(),
                    true));
            return true;
        } catch (DataAccessException exception) {
            String cause = exception.getMostSpecificCause().getMessage();
            if (cause != null && cause.contains("BUSYGROUP")) {
                return true;
            }
            throw exception;
        }
    }

    private List<MapRecord<String, Object, Object>> read() {
        return redis.opsForStream().read(
                Consumer.from(properties.resolvedGroup(), properties.resolvedConsumer()),
                StreamReadOptions.empty()
                        .count(1)
                        .block(Duration.ofMillis(properties.resolvedBlockMs())),
                StreamOffset.create(properties.resolvedStream(), ReadOffset.lastConsumed()));
    }

    /**
     * 消息只在确认本次已处理（含已终态、任务不存在）后 ACK。
     * 锁被占用时保留消息，等持有者结束或崩溃后由 {@link #reclaimStale()} 重新认领；
     * 临时故障同样不 ACK，避免把任务从队列里丢掉。方法包级可见以便测试。
     */
    void handle(MapRecord<String, Object, Object> record) {
        Object rawRunId = record.getValue().get("run_id");
        String runId = rawRunId == null ? null : rawRunId.toString();
        if (runId == null || runId.isBlank()) {
            log.warn("忽略缺少 run_id 的队列消息 {}", record.getId());
            acknowledge(record);
            return;
        }

        ToolRunExecutor.Outcome outcome;
        try {
            outcome = executor.execute(UUID.fromString(runId));
        } catch (IllegalArgumentException exception) {
            log.warn("忽略 run_id 非法的队列消息 {}：{}", record.getId(), runId);
            acknowledge(record);
            return;
        } catch (RuntimeException exception) {
            log.error("处理队列消息失败，保留消息待重试 {}", record.getId(), exception);
            return;
        }

        if (outcome == ToolRunExecutor.Outcome.BUSY) {
            log.debug("任务正由其他 worker 执行，保留消息待认领 run={}", runId);
            return;
        }
        acknowledge(record);
    }

    private void acknowledge(MapRecord<String, Object, Object> record) {
        try {
            redis.opsForStream().acknowledge(
                    properties.resolvedStream(), properties.resolvedGroup(),
                    new RecordId[]{record.getId()});
        } catch (RuntimeException exception) {
            log.warn("ACK 队列消息失败 {}", record.getId(), exception);
        }
    }

    /**
     * 崩溃或重启后，把长时间未确认的消息认领回来。Redis 5 没有 XAUTOCLAIM，用 XPENDING + XCLAIM。
     */
    private void reclaimStale() {
        long now = System.currentTimeMillis();
        if (now - lastReclaim < RECLAIM_INTERVAL_MS) {
            return;
        }
        lastReclaim = now;

        PendingMessages pending = redis.opsForStream().pending(
                properties.resolvedStream(), properties.resolvedGroup(), Range.unbounded(), 100);
        if (pending.isEmpty()) {
            return;
        }

        List<RecordId> stale = new ArrayList<>();
        for (PendingMessage message : pending) {
            if (message.getElapsedTimeSinceLastDelivery().compareTo(RECLAIM_AFTER) >= 0) {
                stale.add(message.getId());
            }
        }
        if (stale.isEmpty()) {
            return;
        }

        List<MapRecord<String, Object, Object>> claimed = redis.opsForStream().claim(
                properties.resolvedStream(),
                properties.resolvedGroup(),
                properties.resolvedConsumer(),
                RECLAIM_AFTER,
                stale.toArray(new RecordId[0]));
        if (claimed != null) {
            claimed.forEach(this::handle);
        }
    }

    private void pause(long millis) {
        try {
            TimeUnit.MILLISECONDS.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
