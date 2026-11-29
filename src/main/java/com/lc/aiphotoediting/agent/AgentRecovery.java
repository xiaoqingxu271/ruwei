package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agent 计划补偿：进程崩溃或 {@code RunRecovery} 把步骤任务判为失败后，
 * 计划可能一直停在 running。由持有补偿租约的实例周期调用，把引用终态任务的步骤
 * 交给 {@link AgentService#continuePlan(UUID)} 回填并继续后续步骤。
 *
 * <p>每轮对每轮对话只推进一个步骤：继续执行会改写计划，下一轮基于最新计划继续，
 * 避免拿着旧快照连续推进。</p>
 */
@Component
public class AgentRecovery {

    private static final Logger log = LoggerFactory.getLogger(AgentRecovery.class);

    private static final int BATCH = 50;

    private final AgentTurnRepository turns;
    private final ToolRunRepository runs;
    private final AgentService agent;

    public AgentRecovery(AgentTurnRepository turns, ToolRunRepository runs, AgentService agent) {
        this.turns = turns;
        this.runs = runs;
        this.agent = agent;
    }

    public void recoverOnce() {
        List<AgentTurn> running = turns.findByStatus(
                RunStatus.running, PageRequest.of(0, BATCH));
        for (AgentTurn turn : running) {
            recoverTurn(turn);
        }
    }

    private void recoverTurn(AgentTurn turn) {
        for (Map<String, Object> step : AgentPlan.copy(turn.getPlan())) {
            String status = AgentPlan.status(step);
            if (!"queued".equals(status) && !AgentPlan.RUNNING.equals(status)) {
                continue;
            }
            Object raw = step.get("run_id");
            if (raw == null) {
                continue;
            }
            UUID runId;
            try {
                runId = UUID.fromString(raw.toString());
            } catch (IllegalArgumentException exception) {
                log.warn("Agent 步骤的 run_id 不合法 turn={} run={}", turn.getId(), raw);
                continue;
            }
            ToolRun run = runs.findById(runId).orElse(null);
            if (run == null || !run.getStatus().isTerminal()) {
                continue;
            }
            try {
                agent.continuePlan(runId);
            } catch (RuntimeException exception) {
                log.warn("回填 Agent 计划失败 turn={} run={}", turn.getId(), runId, exception);
            }
            return;
        }
    }
}
