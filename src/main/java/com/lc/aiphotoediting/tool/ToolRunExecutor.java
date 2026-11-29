package com.lc.aiphotoediting.tool;

import com.lc.aiphotoediting.agent.AgentService;
import com.lc.aiphotoediting.provider.ProviderException;
import com.lc.aiphotoediting.run.RunMetrics;
import com.lc.aiphotoediting.run.RunNotFoundException;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.SessionConflictException;
import com.lc.aiphotoediting.session.SessionRunRecorder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 统一的执行外壳：锁、状态流转与失败兜底集中在此，具体工具只返回结果。
 */
@Service
public class ToolRunExecutor {

    private static final Logger log = LoggerFactory.getLogger(ToolRunExecutor.class);
    private static final Duration LOCK_TTL = Duration.ofMinutes(10);

    private final ToolRunService runs;
    private final StringRedisTemplate redis;
    private final SessionRunRecorder recorder;
    private final AgentService agent;
    private final RunMetrics metrics;
    private final Map<String, ToolHandler> handlers = new LinkedHashMap<>();

    public ToolRunExecutor(ToolRunService runs, StringRedisTemplate redis,
                           SessionRunRecorder recorder, AgentService agent,
                           RunMetrics metrics, List<ToolHandler> handlers) {
        this.runs = runs;
        this.redis = redis;
        this.recorder = recorder;
        this.agent = agent;
        this.metrics = metrics;
        for (ToolHandler handler : handlers) {
            this.handlers.put(handler.tool(), handler);
        }
    }

    /**
     * 执行结果决定队列消息是否 ACK：只有确定本次已处理（或已终态）才 ACK；
     * {@link Outcome#BUSY} 表示锁被其他执行者持有，消息必须留在 pending 里等待认领。
     */
    public enum Outcome {
        EXECUTED,
        ALREADY_FINISHED,
        MISSING,
        BUSY
    }

    public Outcome execute(UUID runId) {
        ToolRun run;
        try {
            run = runs.load(runId);
        } catch (RunNotFoundException exception) {
            log.warn("消息对应的任务不存在 run={}", runId);
            return Outcome.MISSING;
        }

        // 队列重投或 worker 重启后的重复消费不应二次执行
        if (run.getStatus().isTerminal()) {
            return Outcome.ALREADY_FINISHED;
        }

        String lockKey = "lock:run:" + runId;
        if (!lock(lockKey)) {
            log.info("任务已被其他 worker 处理 run={}", runId);
            metrics.lockBusy();
            return Outcome.BUSY;
        }

        boolean started = false;
        try {
            runs.start(runId);
            started = true;

            ToolHandler handler = handlers.get(run.getTool());
            if (handler == null) {
                throw new ToolException("未知的工具：" + run.getTool());
            }

            Map<String, Object> result = handler.execute(run);
            // 先写回会话再标记成功：SSE 终态到达时前端能读到新画布
            recorder.record(run, result);
            runs.succeed(runId, result);
        } catch (ProviderException | ToolException exception) {
            log.warn("工具执行失败 run={} tool={}", runId, run.getTool(), exception);
            failQuietly(runId, started, exception.getMessage());
        } catch (SessionConflictException exception) {
            // 会话被用户或其他任务改过：不覆盖对方结果，任务以可读原因失败
            log.warn("会话写入冲突 run={}：{}", runId, exception.getMessage());
            failQuietly(runId, started, exception.getMessage());
        } catch (IllegalStateException exception) {
            // 状态被其他执行者推进过，例如重复投递；不覆盖已有结果
            log.warn("任务状态冲突，跳过 run={}：{}", runId, exception.getMessage());
        } catch (Exception exception) {
            log.error("工具执行异常 run={} tool={}", runId, run.getTool(), exception);
            failQuietly(runId, started, "执行失败，请重试");
        } finally {
            unlock(lockKey);
        }

        continuePlanQuietly(runId);
        return Outcome.EXECUTED;
    }

    /**
     * Agent 计划里的异步步骤完成后继续后续步骤。续跑失败不影响任务本身的终态。
     */
    private void continuePlanQuietly(UUID runId) {
        try {
            agent.continuePlan(runId);
        } catch (RuntimeException exception) {
            log.warn("继续 Agent 计划失败 run={}", runId, exception);
        }
    }

    private boolean lock(String key) {
        try {
            return Boolean.TRUE.equals(
                    redis.opsForValue().setIfAbsent(key, "1", LOCK_TTL));
        } catch (RuntimeException exception) {
            // Redis 锁不可用时按单 worker 处理，避免任务卡在 queued
            log.warn("获取任务锁失败，继续执行：{}", key, exception);
            return true;
        }
    }

    private void unlock(String key) {
        try {
            redis.delete(key);
        } catch (RuntimeException exception) {
            log.warn("释放任务锁失败：{}", key, exception);
        }
    }

    private void failQuietly(UUID runId, boolean started, String error) {
        if (!started) {
            return;
        }
        try {
            runs.fail(runId, error == null || error.isBlank() ? "执行失败，请重试" : error);
        } catch (RuntimeException exception) {
            log.warn("标记任务失败时出错 run={}", runId, exception);
        }
    }
}
