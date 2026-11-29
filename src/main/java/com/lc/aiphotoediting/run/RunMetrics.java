package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.config.QueueProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * 任务队列与执行的指标。计数在状态流转处累加；积压与状态数量用 Gauge，
 * 只在 Prometheus 抓取时查询，异常时返回 NaN 而不是让抓取失败。
 */
@Component
public class RunMetrics {

    private static final Logger log = LoggerFactory.getLogger(RunMetrics.class);

    private final MeterRegistry registry;
    private final StringRedisTemplate redis;
    private final QueueProperties queue;
    private final Counter enqueued;
    private final Counter enqueueFailed;
    private final Counter recovered;
    private final Counter lockBusy;

    public RunMetrics(MeterRegistry registry, ToolRunRepository runs,
                      StringRedisTemplate redis, QueueProperties queue) {
        this.registry = registry;
        this.redis = redis;
        this.queue = queue;
        this.enqueued = Counter.builder("retouch.runs.enqueued")
                .description("投递到 Redis Streams 的任务数")
                .register(registry);
        this.enqueueFailed = Counter.builder("retouch.runs.enqueue_failed")
                .description("投递失败的任务数")
                .register(registry);
        this.recovered = Counter.builder("retouch.runs.recovered")
                .description("崩溃恢复后重新排队的任务数")
                .register(registry);
        this.lockBusy = Counter.builder("retouch.runs.lock_busy")
                .description("执行锁被其他 worker 占用的次数")
                .register(registry);

        Gauge.builder("retouch.queue.pending", this, RunMetrics::pendingMessages)
                .description("消费者组中尚未 ACK 的消息数")
                .baseUnit("messages")
                .register(registry);

        for (RunStatus status : List.of(RunStatus.queued, RunStatus.running)) {
            Gauge.builder("retouch.runs.current", () -> countByStatus(runs, status))
                    .tag("status", status.name())
                    .description("当前处于该状态的任务数")
                    .register(registry);
        }
    }

    public void enqueued() {
        enqueued.increment();
    }

    public void enqueueFailed() {
        enqueueFailed.increment();
    }

    public void started(ToolRun run) {
        Counter.builder("retouch.runs.started")
                .tag("tool", run.getTool())
                .description("开始执行的任务数")
                .register(registry)
                .increment();
    }

    /**
     * 终态统一落点：成功 / 失败 / 取消都记次数，有起止时间的再记耗时。
     */
    public void finished(ToolRun run) {
        Counter.builder("retouch.runs.finished")
                .tag("tool", run.getTool())
                .tag("outcome", run.getStatus().name())
                .description("进入终态的任务数")
                .register(registry)
                .increment();

        if (run.getStartedAt() != null && run.getFinishedAt() != null) {
            Timer.builder("retouch.runs.duration")
                    .tag("tool", run.getTool())
                    .tag("outcome", run.getStatus().name())
                    .description("任务从开始到终态的耗时")
                    .register(registry)
                    .record(Duration.between(run.getStartedAt(), run.getFinishedAt()));
        }
    }

    public void recovered() {
        recovered.increment();
    }

    public void lockBusy() {
        lockBusy.increment();
    }

    private double pendingMessages() {
        if (!queue.enabled()) {
            return 0;
        }
        try {
            var summary = redis.opsForStream().pending(
                    queue.resolvedStream(), queue.resolvedGroup());
            return summary == null ? 0 : summary.getTotalPendingMessages();
        } catch (RuntimeException exception) {
            log.debug("读取队列积压失败：{}", exception.getMessage());
            return Double.NaN;
        }
    }

    private static double countByStatus(ToolRunRepository runs, RunStatus status) {
        try {
            return runs.countByStatus(status);
        } catch (RuntimeException exception) {
            return Double.NaN;
        }
    }
}
