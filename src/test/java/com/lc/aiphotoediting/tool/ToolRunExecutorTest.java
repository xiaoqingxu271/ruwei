package com.lc.aiphotoediting.tool;

import com.lc.aiphotoediting.agent.AgentService;
import com.lc.aiphotoediting.run.RunMetrics;
import com.lc.aiphotoediting.run.RunNotFoundException;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.SessionConflictException;
import com.lc.aiphotoediting.session.SessionRunRecorder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ToolRunExecutorTest {

    @Mock
    private ToolRunService runs;

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private ValueOperations<String, String> values;

    @Mock
    private SessionRunRecorder recorder;

    @Mock
    private AgentService agent;

    @Mock
    private RunMetrics metrics;

    @Mock
    private ToolHandler handler;

    private final UUID runId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final String lockKey = "lock:run:" + runId;

    @Test
    void reportsBusyWhenAnotherWorkerHoldsTheLock() {
        ToolRun run = queuedRun();
        when(runs.load(runId)).thenReturn(run);
        lockResult(false);

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.BUSY);

        verify(runs, never()).start(any());
        verify(handler, never()).execute(any());
        verify(recorder, never()).record(any(), any());
        verify(metrics).lockBusy();
    }

    @Test
    void executesHandlerAndReturnsExecuted() {
        ToolRun run = queuedRun();
        Map<String, Object> result = Map.of("asset_ids", List.of("a"));
        when(runs.load(runId)).thenReturn(run);
        lockResult(true);
        when(handler.execute(run)).thenReturn(result);

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.EXECUTED);

        verify(runs).start(runId);
        verify(recorder).record(run, result);
        verify(runs).succeed(runId, result);
        verify(agent).continuePlan(runId);
        verify(redis).delete(lockKey);
    }

    @Test
    void marksFailedHandlerAsExecutedSoTheMessageCanBeAcked() {
        ToolRun run = queuedRun();
        when(runs.load(runId)).thenReturn(run);
        lockResult(true);
        when(handler.execute(run)).thenThrow(new ToolException("模型超时"));

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.EXECUTED);

        verify(runs).fail(runId, "模型超时");
        verify(runs, never()).succeed(any(), any());
    }

    @Test
    void failsTheRunWhenTheSessionWasModifiedConcurrently() {
        ToolRun run = queuedRun();
        when(runs.load(runId)).thenReturn(run);
        lockResult(true);
        when(handler.execute(run)).thenReturn(Map.of());
        doThrow(new SessionConflictException(new IllegalStateException("stale")))
                .when(recorder).record(eq(run), any());

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.EXECUTED);

        verify(runs).fail(runId, "画布已被其他操作修改，请刷新后重试");
        verify(runs, never()).succeed(any(), any());
    }

    @Test
    void skipsTerminalRunWithoutTouchingTheLock() {
        ToolRun run = queuedRun();
        run.start(Instant.now());
        run.succeed(Map.of(), Instant.now());
        when(runs.load(runId)).thenReturn(run);

        assertThat(executor().execute(runId))
                .isEqualTo(ToolRunExecutor.Outcome.ALREADY_FINISHED);

        verify(redis, never()).opsForValue();
    }

    @Test
    void reportsMissingRun() {
        when(runs.load(runId)).thenThrow(new RunNotFoundException());

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.MISSING);

        verify(redis, never()).opsForValue();
    }

    private ToolRunExecutor executor() {
        when(handler.tool()).thenReturn("generate_image");
        return new ToolRunExecutor(runs, redis, recorder, agent, metrics, List.of(handler));
    }

    private ToolRun queuedRun() {
        return new ToolRun(userId, null, "generate_image", Map.of());
    }

    private void lockResult(boolean acquired) {
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(lockKey), eq("1"), eq(Duration.ofMinutes(10))))
                .thenReturn(acquired);
    }
}
