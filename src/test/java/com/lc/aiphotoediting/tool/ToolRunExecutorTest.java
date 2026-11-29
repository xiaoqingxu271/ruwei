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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    private RunLock lock;

    @Mock
    private RunLock.Lease lease;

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
        when(lock.acquire(lockKey)).thenReturn(Optional.empty());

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
        lockAcquired();
        when(handler.execute(run)).thenReturn(result);

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.EXECUTED);

        verify(runs).start(runId);
        verify(runs).complete(eq(runId), eq(result), any());
        verify(agent).continuePlan(runId);
        verify(lease).close();
    }

    @Test
    void marksFailedHandlerAsExecutedSoTheMessageCanBeAcked() {
        ToolRun run = queuedRun();
        when(runs.load(runId)).thenReturn(run);
        lockAcquired();
        when(handler.execute(run)).thenThrow(new ToolException("模型超时"));

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.EXECUTED);

        verify(runs).fail(runId, "模型超时");
        verify(runs, never()).complete(any(), any(), any());
    }

    @Test
    void failsTheRunWhenTheSessionWasModifiedConcurrently() {
        ToolRun run = queuedRun();
        when(runs.load(runId)).thenReturn(run);
        lockAcquired();
        when(handler.execute(run)).thenReturn(Map.of());
        doThrow(new SessionConflictException(new IllegalStateException("stale")))
                .when(runs).complete(eq(runId), any(), any());

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.EXECUTED);

        verify(runs).fail(runId, "画布已被其他操作修改，请刷新后重试");
        verify(runs, never()).succeed(any(), any());
    }

    @Test
    void skipsWritebackAndFailureWhenTheRunWasCanceledMidFlight() {
        ToolRun run = queuedRun();
        when(runs.load(runId)).thenReturn(run);
        lockAcquired();
        when(handler.execute(run)).thenReturn(Map.of("asset_ids", List.of("a")));
        doThrow(new IllegalStateException("任务状态 canceled 不能完成"))
                .when(runs).complete(eq(runId), any(), any());

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.EXECUTED);

        verify(recorder, never()).record(any(), any());
        verify(runs, never()).fail(any(), any());
        verify(agent).continuePlan(runId);
    }

    @Test
    void skipsTerminalRunWithoutTouchingTheLock() {
        ToolRun run = queuedRun();
        run.start(Instant.now());
        run.succeed(Map.of(), Instant.now());
        when(runs.load(runId)).thenReturn(run);

        assertThat(executor().execute(runId))
                .isEqualTo(ToolRunExecutor.Outcome.ALREADY_FINISHED);

        verify(lock, never()).acquire(any());
    }

    @Test
    void reportsMissingRun() {
        when(runs.load(runId)).thenThrow(new RunNotFoundException());

        assertThat(executor().execute(runId)).isEqualTo(ToolRunExecutor.Outcome.MISSING);

        verify(lock, never()).acquire(any());
    }

    private ToolRunExecutor executor() {
        when(handler.tool()).thenReturn("generate_image");
        return new ToolRunExecutor(runs, lock, recorder, agent, metrics, List.of(handler));
    }

    private ToolRun queuedRun() {
        return new ToolRun(userId, null, "generate_image", Map.of());
    }

    private void lockAcquired() {
        when(lock.acquire(lockKey)).thenReturn(Optional.of(lease));
    }
}
