package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 进程崩溃或补偿扫描把步骤任务判死后，轮询把 Agent 计划从「一直 running」拉回终态。
 */
@ExtendWith(MockitoExtension.class)
class AgentRecoveryTest {

    @Mock
    private AgentTurnRepository turns;

    @Mock
    private ToolRunRepository runs;

    @Mock
    private AgentService agent;

    @Test
    void continuesPlanWhenTheStepRunIsAlreadyTerminal() {
        UUID runId = UUID.randomUUID();
        ToolRun failed = run(RunStatus.failed);
        when(turns.findByStatus(eq(RunStatus.running), any(Pageable.class)))
                .thenReturn(List.of(turn(runId, "queued")));
        when(runs.findById(runId)).thenReturn(Optional.of(failed));

        new AgentRecovery(turns, runs, agent).recoverOnce();

        verify(agent).continuePlan(runId);
    }

    @Test
    void leavesPlanAloneWhileTheStepRunIsStillActive() {
        UUID runId = UUID.randomUUID();
        ToolRun active = run(RunStatus.running);
        when(turns.findByStatus(eq(RunStatus.running), any(Pageable.class)))
                .thenReturn(List.of(turn(runId, "running")));
        when(runs.findById(runId)).thenReturn(Optional.of(active));

        new AgentRecovery(turns, runs, agent).recoverOnce();

        verifyNoInteractions(agent);
    }

    @Test
    void ignoresStepsThatAlreadyReachedATerminalStatus() {
        UUID runId = UUID.randomUUID();
        when(turns.findByStatus(eq(RunStatus.running), any(Pageable.class)))
                .thenReturn(List.of(turn(runId, "succeeded")));

        new AgentRecovery(turns, runs, agent).recoverOnce();

        verifyNoInteractions(agent, runs);
    }

    @Test
    void keepsRecoveringOtherTurnsWhenOneFails() {
        UUID firstRun = UUID.randomUUID();
        UUID secondRun = UUID.randomUUID();
        ToolRun failed = run(RunStatus.failed);
        ToolRun succeeded = run(RunStatus.succeeded);
        when(turns.findByStatus(eq(RunStatus.running), any(Pageable.class)))
                .thenReturn(List.of(turn(firstRun, "queued"), turn(secondRun, "queued")));
        when(runs.findById(firstRun)).thenReturn(Optional.of(failed));
        when(runs.findById(secondRun)).thenReturn(Optional.of(succeeded));
        doThrow(new IllegalStateException("并发改写")).when(agent).continuePlan(firstRun);

        new AgentRecovery(turns, runs, agent).recoverOnce();

        verify(agent).continuePlan(firstRun);
        verify(agent).continuePlan(secondRun);
    }

    private static AgentTurn turn(UUID runId, String stepStatus) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("id", "s1");
        step.put("tool", "adjust_image");
        step.put("status", stepStatus);
        step.put("run_id", runId.toString());
        return new AgentTurn(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                1, "调色亮一点", "", List.of(step), RunStatus.running, null);
    }

    private static ToolRun run(RunStatus status) {
        ToolRun run = mock(ToolRun.class);
        when(run.getStatus()).thenReturn(status);
        return run;
    }
}
