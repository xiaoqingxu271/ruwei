package com.lc.aiphotoediting.queue;

import com.lc.aiphotoediting.config.QueueProperties;
import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunRepository;
import com.lc.aiphotoediting.run.ToolRunService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RunRecoveryTest {

    @Mock
    private ToolRunRepository runs;

    @Mock
    private ToolRunService service;

    @Mock
    private RunQueue queue;

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private ValueOperations<String, String> values;

    @Mock
    private com.lc.aiphotoediting.agent.AgentRecovery agentRecovery;

    private RunRecovery recovery;

    @BeforeEach
    void setUp() {
        QueueProperties properties = new QueueProperties(
                true, true, "retouch-test:runs", "workers", "test-worker", 2000, 10_000);
        recovery = new RunRecovery(runs, service, queue, redis, properties, agentRecovery);
    }

    @Test
    void onlyTheLeaseHolderScans() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(
                eq(RunRecovery.LEADER_KEY), anyString(), eq(RunRecovery.LEADER_TTL)))
                .thenReturn(false);
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenReturn(0L);

        recovery.sweep();

        verifyNoInteractions(runs, service, queue);
    }

    @Test
    void scansAfterAcquiringTheLease() {
        UUID id = UUID.randomUUID();
        ToolRun queued = runWithId(id);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(
                eq(RunRecovery.LEADER_KEY), anyString(), eq(RunRecovery.LEADER_TTL)))
                .thenReturn(true);
        when(runs.findByStatusAndCreatedAtBefore(
                eq(RunStatus.queued), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(queued));
        when(values.setIfAbsent(eq(RunRecovery.REQUEUE_KEY_PREFIX + id),
                anyString(), eq(RunRecovery.REQUEUE_TTL))).thenReturn(true);

        recovery.sweep();

        verify(queue).enqueue(id);
    }

    @Test
    void stopReleasesTheLeaseForFastFailover() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(
                eq(RunRecovery.LEADER_KEY), anyString(), eq(RunRecovery.LEADER_TTL)))
                .thenReturn(true);
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenReturn(1L);
        recovery.sweep();

        recovery.stop();

        verify(redis).execute(
                argThat(script -> script.getScriptAsString().contains("del")),
                eq(List.of(RunRecovery.LEADER_KEY)),
                anyString());
    }

    @Test
    void requeuesQueuedRunThatNeverReachedTheStream() {
        UUID id = UUID.randomUUID();
        ToolRun queued = runWithId(id);
        when(runs.findByStatusAndCreatedAtBefore(
                eq(RunStatus.queued), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(queued));
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(RunRecovery.REQUEUE_KEY_PREFIX + id),
                anyString(), eq(RunRecovery.REQUEUE_TTL))).thenReturn(true);

        recovery.recoverOnce();

        verify(queue).enqueue(id);
    }

    @Test
    void doesNotRequeueAgainWhileTheMarkerIsFresh() {
        UUID id = UUID.randomUUID();
        ToolRun queued = runWithId(id);
        when(runs.findByStatusAndCreatedAtBefore(
                eq(RunStatus.queued), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(queued));
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(RunRecovery.REQUEUE_KEY_PREFIX + id),
                anyString(), eq(RunRecovery.REQUEUE_TTL))).thenReturn(false);

        recovery.recoverOnce();

        verify(queue, never()).enqueue(any());
    }

    @Test
    void retriesTheRequeueAfterAFailedEnqueue() {
        UUID id = UUID.randomUUID();
        ToolRun queued = runWithId(id);
        when(runs.findByStatusAndCreatedAtBefore(
                eq(RunStatus.queued), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(queued));
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(RunRecovery.REQUEUE_KEY_PREFIX + id),
                anyString(), eq(RunRecovery.REQUEUE_TTL))).thenReturn(true);
        org.mockito.Mockito.doThrow(new com.lc.aiphotoediting.queue.QueueException("down"))
                .when(queue).enqueue(id);

        recovery.recoverOnce();

        verify(redis).delete(RunRecovery.REQUEUE_KEY_PREFIX + id);
    }

    @Test
    void alsoReconcilesAgentPlansAfterRunRecovery() {
        recovery.recoverOnce();

        verify(agentRecovery).recoverOnce();
    }

    @Test
    void recoversAbandonedRunningRunWhenTheLockIsGone() {
        UUID id = UUID.randomUUID();
        ToolRun running = runWithId(id);
        ToolRun recovered = mock(ToolRun.class);
        when(recovered.getStatus()).thenReturn(RunStatus.queued);
        when(recovered.getId()).thenReturn(id);
        when(recovered.getRetries()).thenReturn(1);
        when(runs.findByStatusAndStartedAtBefore(
                eq(RunStatus.running), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(running));
        when(redis.hasKey("lock:run:" + id)).thenReturn(false);
        when(service.recover(id, RunRecovery.MAX_RECOVERIES)).thenReturn(recovered);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq(RunRecovery.REQUEUE_KEY_PREFIX + id),
                anyString(), eq(RunRecovery.REQUEUE_TTL))).thenReturn(true);

        recovery.recoverOnce();

        verify(queue).enqueue(id);
    }

    @Test
    void leavesRunningRunAloneWhileTheLockIsHeld() {
        UUID id = UUID.randomUUID();
        ToolRun running = runWithId(id);
        when(runs.findByStatusAndStartedAtBefore(
                eq(RunStatus.running), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(running));
        when(redis.hasKey("lock:run:" + id)).thenReturn(true);

        recovery.recoverOnce();

        verifyNoInteractions(service, queue);
    }

    @Test
    void doesNotRequeueWhenRecoveriesAreExhausted() {
        UUID id = UUID.randomUUID();
        ToolRun running = runWithId(id);
        ToolRun failed = mock(ToolRun.class);
        when(failed.getStatus()).thenReturn(RunStatus.failed);
        when(runs.findByStatusAndStartedAtBefore(
                eq(RunStatus.running), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(running));
        when(redis.hasKey("lock:run:" + id)).thenReturn(false);
        when(service.recover(id, RunRecovery.MAX_RECOVERIES)).thenReturn(failed);

        recovery.recoverOnce();

        verify(queue, never()).enqueue(any());
    }

    @Test
    void keepsScanningWhenAnotherInstanceAlreadyAdvancedTheRun() {
        UUID id = UUID.randomUUID();
        ToolRun running = runWithId(id);
        when(runs.findByStatusAndStartedAtBefore(
                eq(RunStatus.running), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(running));
        when(redis.hasKey("lock:run:" + id)).thenReturn(false);
        when(service.recover(id, RunRecovery.MAX_RECOVERIES))
                .thenThrow(new IllegalStateException("任务状态 queued 不能恢复"));

        recovery.recoverOnce();

        verify(queue, never()).enqueue(any());
    }

    private static ToolRun runWithId(UUID id) {
        ToolRun run = mock(ToolRun.class);
        when(run.getId()).thenReturn(id);
        return run;
    }
}
