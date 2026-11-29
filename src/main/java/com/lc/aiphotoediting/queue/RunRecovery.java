package com.lc.aiphotoediting.queue;

import com.lc.aiphotoediting.config.QueueProperties;
import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunRepository;
import com.lc.aiphotoediting.run.ToolRunService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 队列补偿：修复「库里是 queued/running，但队列里没有可消费消息」的任务。
 *
 * <ul>
 *   <li>queued 超过 {@value #QUEUED_GRACE_SECONDS} 秒：重新投递，覆盖 create 提交后、
 *       XADD 之前崩溃的窗口；</li>
 *   <li>running 超过 {@value #RUNNING_STALE_MINUTES} 分钟且任务锁已不存在：说明执行进程已退出，
 *       把状态放回 queued 再投递；锁还在说明任务仍在执行，跳过；</li>
 *   <li>同一任务最多恢复 {@value #MAX_RECOVERIES} 次，超过直接标记失败，避免反复崩溃的任务占住队列。</li>
 * </ul>
 *
 * 重复投递本身是安全的：{@link com.lc.aiphotoediting.tool.ToolRunExecutor} 按终态与执行锁去重。
 */
@Component
public class RunRecovery implements SmartLifecycle {

    static final int QUEUED_GRACE_SECONDS = 30;
    static final int RUNNING_STALE_MINUTES = 15;
    static final int MAX_RECOVERIES = 3;
    static final long INTERVAL_MS = 60_000;
    private static final int BATCH = 50;

    private static final Logger log = LoggerFactory.getLogger(RunRecovery.class);

    private final ToolRunRepository runs;
    private final ToolRunService service;
    private final RunQueue queue;
    private final StringRedisTemplate redis;
    private final QueueProperties properties;

    private volatile boolean running;
    private Thread thread;

    public RunRecovery(ToolRunRepository runs, ToolRunService service, RunQueue queue,
                       StringRedisTemplate redis, QueueProperties properties) {
        this.runs = runs;
        this.service = service;
        this.queue = queue;
        this.redis = redis;
        this.properties = properties;
    }

    @Override
    public void start() {
        if (!properties.enabled() || !properties.recoveryEnabled() || running) {
            return;
        }
        running = true;
        thread = Thread.ofVirtual().name("run-recovery").start(this::loop);
        log.info("任务补偿已启动");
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
        while (running) {
            try {
                recoverOnce();
            } catch (RuntimeException exception) {
                if (!running) {
                    break;
                }
                log.warn("任务补偿扫描失败，稍后重试", exception);
            }
            pause();
        }
    }

    /** 启动后立即执行一次，之后每分钟一次；包级可见以便测试。 */
    void recoverOnce() {
        Instant now = Instant.now();
        requeueStaleQueued(now);
        recoverAbandonedRunning(now);
    }

    private void requeueStaleQueued(Instant now) {
        List<ToolRun> queued = runs.findByStatusAndCreatedAtBefore(
                RunStatus.queued,
                now.minus(Duration.ofSeconds(QUEUED_GRACE_SECONDS)),
                PageRequest.of(0, BATCH));
        for (ToolRun run : queued) {
            enqueue(run.getId());
        }
    }

    private void recoverAbandonedRunning(Instant now) {
        List<ToolRun> running = runs.findByStatusAndStartedAtBefore(
                RunStatus.running,
                now.minus(Duration.ofMinutes(RUNNING_STALE_MINUTES)),
                PageRequest.of(0, BATCH));
        for (ToolRun run : running) {
            if (lockHeld(run.getId())) {
                continue;
            }
            try {
                ToolRun recovered = service.recover(run.getId(), MAX_RECOVERIES);
                if (recovered.getStatus() == RunStatus.queued) {
                    log.warn("任务执行中断，重新投递 run={} retries={}",
                            run.getId(), recovered.getRetries());
                    enqueue(recovered.getId());
                } else {
                    log.warn("任务中断次数过多，标记失败 run={} status={}",
                            run.getId(), recovered.getStatus());
                }
            } catch (IllegalStateException exception) {
                // 状态已被其他实例或 worker 推进，下一轮再看
                log.debug("恢复任务时状态已变化 run={}：{}", run.getId(), exception.getMessage());
            }
        }
    }

    private boolean lockHeld(UUID runId) {
        try {
            return Boolean.TRUE.equals(redis.hasKey("lock:run:" + runId));
        } catch (RuntimeException exception) {
            // 无法确认锁状态时保守跳过，等 Redis 恢复
            log.warn("读取任务锁失败，跳过本轮恢复 run={}", runId, exception);
            return true;
        }
    }

    private void enqueue(UUID runId) {
        try {
            queue.enqueue(runId);
            log.info("重新投递任务 run={}", runId);
        } catch (RuntimeException exception) {
            log.warn("重新投递任务失败 run={}，下一轮重试", runId, exception);
        }
    }

    private void pause() {
        try {
            TimeUnit.MILLISECONDS.sleep(INTERVAL_MS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
