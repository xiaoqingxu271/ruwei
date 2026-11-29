package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.SelectionService;
import com.lc.aiphotoediting.session.SessionService;
import com.lc.aiphotoediting.session.SessionToolService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 确认/重试必须先原子占用这一轮对话，再执行步骤；占用失败时不能有任何工具副作用。
 */
@ExtendWith(MockitoExtension.class)
class AgentTurnClaimTest {

    @Mock
    private SessionService sessions;

    @Mock
    private SessionToolService tools;

    @Mock
    private AgentTurnRepository turns;

    @Mock
    private ToolRunService runs;

    @Mock
    private ToolRegistry registry;

    @Mock
    private Planner planner;

    @Mock
    private SelectionService selections;

    private final UUID userId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final UUID turnId = UUID.randomUUID();

    private AgentService agent;

    @BeforeEach
    void setUp() {
        agent = new AgentService(sessions, tools, turns, runs, registry, planner, selections);
    }

    @Test
    void confirmClaimsTheTurnBeforeSubmittingSteps() {
        AgentTurn turn = turn(RunStatus.queued, AgentPlan.PENDING);
        when(turns.findByIdAndSessionIdAndUserId(turnId, sessionId, userId))
                .thenReturn(Optional.of(turn));
        when(turns.saveAndFlush(turn))
                .thenThrow(new OptimisticLockingFailureException("已被另一请求确认"));

        assertThatThrownBy(() -> agent.confirm(userId, sessionId, turnId))
                .isInstanceOf(OptimisticLockingFailureException.class);

        verifyNoInteractions(tools);
    }

    @Test
    void retryClaimsTheTurnBeforeSubmittingSteps() {
        AgentTurn turn = turn(RunStatus.failed, AgentPlan.FAILED);
        when(turns.findByIdAndSessionIdAndUserId(turnId, sessionId, userId))
                .thenReturn(Optional.of(turn));
        when(turns.saveAndFlush(turn))
                .thenThrow(new OptimisticLockingFailureException("已被另一请求重试"));

        assertThatThrownBy(() -> agent.retry(userId, sessionId, turnId))
                .isInstanceOf(OptimisticLockingFailureException.class);

        verifyNoInteractions(tools);
        verify(turns, org.mockito.Mockito.never()).save(any());
    }

    private AgentTurn turn(RunStatus status, String stepStatus) {
        Map<String, Object> step = Map.of(
                "id", "s1",
                "tool", "flip_layer",
                "params", Map.of("direction", "horizontal"),
                "status", stepStatus);
        return new AgentTurn(turnId, userId, sessionId, 1, "水平翻转", "",
                List.of(step), status, null);
    }
}
