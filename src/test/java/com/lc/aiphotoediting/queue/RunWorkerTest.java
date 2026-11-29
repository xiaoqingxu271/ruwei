package com.lc.aiphotoediting.queue;

import com.lc.aiphotoediting.config.QueueProperties;
import com.lc.aiphotoediting.tool.ToolRunExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RunWorkerTest {

    private static final String STREAM = "retouch-test:runs";
    private static final String GROUP = "workers";

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private StreamOperations<String, Object, Object> streamOps;

    @Mock
    private ToolRunExecutor executor;

    private RunWorker worker;
    private final UUID runId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        QueueProperties properties = new QueueProperties(
                true, true, STREAM, GROUP, "test-worker", 2000, 10_000);
        worker = new RunWorker(redis, properties, executor);
    }

    @Test
    void acknowledgesAfterTheRunFinished() {
        when(executor.execute(runId)).thenReturn(ToolRunExecutor.Outcome.EXECUTED);
        ackAvailable();

        worker.handle(record(runId.toString()));

        verify(streamOps).acknowledge(eq(STREAM), eq(GROUP), any(RecordId[].class));
    }

    @Test
    void keepsTheMessagePendingWhenTheLockIsTaken() {
        when(executor.execute(runId)).thenReturn(ToolRunExecutor.Outcome.BUSY);

        worker.handle(record(runId.toString()));

        verify(streamOps, never()).acknowledge(anyString(), anyString(), any(RecordId[].class));
    }

    @Test
    void keepsTheMessagePendingOnUnexpectedFailure() {
        when(executor.execute(runId)).thenThrow(new IllegalStateException("数据库暂时不可用"));

        worker.handle(record(runId.toString()));

        verify(streamOps, never()).acknowledge(anyString(), anyString(), any(RecordId[].class));
    }

    @Test
    void acknowledgesTerminalAndMissingRuns() {
        when(executor.execute(runId)).thenReturn(ToolRunExecutor.Outcome.ALREADY_FINISHED);
        ackAvailable();

        worker.handle(record(runId.toString()));

        verify(streamOps).acknowledge(eq(STREAM), eq(GROUP), any(RecordId[].class));
    }

    @Test
    void acknowledgesPoisonMessages() {
        ackAvailable();

        worker.handle(record(""));
        worker.handle(record("not-a-uuid"));

        verify(streamOps, org.mockito.Mockito.times(2))
                .acknowledge(eq(STREAM), eq(GROUP), any(RecordId[].class));
    }

    private void ackAvailable() {
        when(redis.opsForStream()).thenReturn(streamOps);
    }

    private static MapRecord<String, Object, Object> record(String runId) {
        Map<Object, Object> payload = new java.util.HashMap<>();
        payload.put("run_id", runId);
        return MapRecord.<String, Object, Object>create(STREAM, payload);
    }
}
