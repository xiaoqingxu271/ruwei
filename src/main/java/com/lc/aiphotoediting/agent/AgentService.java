package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.dto.MessageIn;
import com.lc.aiphotoediting.agent.dto.TurnOut;
import com.lc.aiphotoediting.agent.tool.CanvasBrief;
import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.agent.tool.UnknownToolException;
import com.lc.aiphotoediting.canvas.CanvasToolException;
import com.lc.aiphotoediting.queue.QueueException;
import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.run.dto.RunOut;
import com.lc.aiphotoediting.session.SelectionService;
import com.lc.aiphotoediting.session.SessionService;
import com.lc.aiphotoediting.session.SessionToolService;
import com.lc.aiphotoediting.session.dto.SessionDetailOut;
import com.lc.aiphotoediting.session.dto.ToolInvokeIn;
import com.lc.aiphotoediting.session.dto.ToolInvokeOut;
import com.lc.aiphotoediting.tool.ToolParamException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 一轮对话的规划、落库与计划执行。
 * 不包大事务：每个工具步骤复用 {@link SessionToolService} 自己的事务，失败只影响该步骤。
 */
@Service
public class AgentService {

    private final SessionService sessions;
    private final SessionToolService tools;
    private final AgentTurnRepository turns;
    private final ToolRunService runs;
    private final ToolRegistry registry;
    private final Planner planner;
    private final SelectionService selections;

    public AgentService(SessionService sessions, SessionToolService tools,
                        AgentTurnRepository turns, ToolRunService runs,
                        ToolRegistry registry, Planner planner,
                        SelectionService selections) {
        this.sessions = sessions;
        this.tools = tools;
        this.turns = turns;
        this.runs = runs;
        this.registry = registry;
        this.planner = planner;
        this.selections = selections;
    }

    public List<TurnOut> list(UUID userId, UUID sessionId) {
        sessions.detail(userId, sessionId);
        return turns.findBySessionIdOrderByCreatedAtAsc(sessionId).stream()
                .map(turn -> TurnOut.of(turn, registry))
                .toList();
    }

    public void ensureSession(UUID userId, UUID sessionId) {
        sessions.detail(userId, sessionId);
    }

    public TurnOut send(UUID userId, UUID sessionId, MessageIn input) {
        return send(userId, sessionId, input, PlanListener.NONE);
    }

    public TurnOut send(UUID userId, UUID sessionId, MessageIn input, PlanListener listener) {
        PlanListener progress = PlanListener.orNone(listener);
        SessionDetailOut session = sessions.detail(userId, sessionId);
        PlanResult planned;
        try {
            progress.phase("正在理解需求，规划步骤…");
            planned = planner.plan(input.text(), CanvasBrief.describe(session), progress);
            progress.phase("正在整理步骤…");
        } catch (PlannerUnavailableException exception) {
            AgentTurn failed = new AgentTurn(UUID.randomUUID(), userId, sessionId,
                    session.revision(), input.text(), "", List.of(),
                    RunStatus.failed, exception.getMessage());
            return save(failed);
        }

        List<ToolCall> calls = new ArrayList<>();
        String reply = planned.reply();
        try {
            for (ToolCall call : planned.calls()) {
                registry.specOf(call.tool());
                calls.add(call);
            }
        } catch (UnknownToolException exception) {
            calls.clear();
            reply = "这一步暂时执行不了：" + exception.getMessage();
        }
        if (calls.size() > AgentPlan.MAX_STEPS) {
            calls.clear();
            reply = "计划超过 " + AgentPlan.MAX_STEPS + " 步，请拆成多次说明";
        }
        pinSelection(userId, sessionId, session.revision(), calls);

        AgentTurn turn = new AgentTurn(UUID.randomUUID(), userId, sessionId,
                session.revision(), input.text(), "", List.of(), RunStatus.succeeded, null);

        if (calls.isEmpty()) {
            turn.setReply(AgentPlan.spoken(reply, List.of(), registry));
            return save(turn);
        }

        List<Map<String, Object>> steps = AgentPlan.assemble(calls);
        AgentPlan.Problem problem = AgentPlan.findProblem(steps, registry);
        if (problem != null) {
            steps.stream()
                    .filter(step -> problem.stepId() != null
                            && problem.stepId().equals(String.valueOf(step.get("id"))))
                    .findFirst()
                    .ifPresent(step -> step.put("status", AgentPlan.FAILED));
            turn.setPlan(steps);
            turn.setReply("这条指令暂时执行不了，请调整后重试。");
            turn.setStatus(RunStatus.failed);
            turn.setError(problem.message());
            return save(turn);
        }

        AgentPlan.markApproval(steps, registry);
        boolean waiting = AgentPlan.hasWaiting(steps);
        turn.setPlan(steps);
        turn.setReply(waiting && calls.size() == 1
                ? "「" + registry.labelOf(calls.get(0).tool(), calls.get(0).params())
                + "」需要确认后再执行，确认后开始。"
                : AgentPlan.spoken(reply, calls, registry));
        if (calls.size() == 1 && !waiting) {
            turn.setStatus(RunStatus.running);
            return execute(turns.save(turn), userId, progress);
        }

        turn.setStatus(RunStatus.queued);
        return save(turn);
    }

    public TurnOut confirm(UUID userId, UUID sessionId, UUID turnId) {
        AgentTurn turn = requireTurn(userId, sessionId, turnId);
        if (turn.getStatus() != RunStatus.queued) {
            throw new CannotConfirmTurnException();
        }
        List<Map<String, Object>> plan = AgentPlan.copy(turn.getPlan());
        AgentPlan.approve(plan);
        turn.setPlan(plan);
        turn.setStatus(RunStatus.running);
        // 先原子占用这一轮，再提交步骤；并发确认的后到者在这里失败，不会重复执行
        turn = turns.saveAndFlush(turn);
        return execute(turn, userId);
    }

    public TurnOut cancel(UUID userId, UUID sessionId, UUID turnId) {
        AgentTurn turn = requireTurn(userId, sessionId, turnId);
        if (turn.getStatus().isTerminal()) {
            throw new CannotCancelTurnException();
        }
        List<Map<String, Object>> plan = AgentPlan.copy(turn.getPlan());
        cancelRuns(plan);
        AgentPlan.cancelRemaining(plan);
        turn.setPlan(plan);
        turn.setStatus(RunStatus.canceled);
        turn.setReply("已取消，剩余步骤未执行。");
        return TurnOut.of(turns.saveAndFlush(turn), registry);
    }

    /**
     * 取消已提交但未结束的任务；已终态或找不到的 run 忽略，不影响整轮取消。
     */
    private void cancelRuns(List<Map<String, Object>> plan) {
        for (Map<String, Object> step : plan) {
            String status = AgentPlan.status(step);
            Object raw = step.get("run_id");
            if (raw == null || !("queued".equals(status) || AgentPlan.RUNNING.equals(status))) {
                continue;
            }
            try {
                ToolRun run = runs.load(UUID.fromString(raw.toString()));
                if (!run.getStatus().isTerminal()) {
                    runs.cancel(run.getId());
                }
            } catch (RuntimeException exception) {
                // run 已不存在或已结束：继续取消其余步骤
            }
        }
    }

    public TurnOut retry(UUID userId, UUID sessionId, UUID turnId) {
        AgentTurn turn = requireTurn(userId, sessionId, turnId);
        if (turn.getStatus() != RunStatus.failed) {
            throw new CannotRetryTurnException();
        }

        List<Map<String, Object>> plan = AgentPlan.copy(turn.getPlan());
        boolean retryable = false;
        for (Map<String, Object> step : plan) {
            String status = AgentPlan.status(step);
            if (AgentPlan.SUCCEEDED.equals(status) || AgentPlan.CANCELED.equals(status)) {
                continue;
            }
            step.put("run_id", null);
            step.put("status", AgentPlan.PENDING);
            retryable = true;
        }
        if (!retryable) {
            throw new CannotRetryTurnException();
        }

        turn.setPlan(plan);
        turn.setStatus(RunStatus.running);
        turn.setError(null);
        // 与确认相同：先占用再执行，重复点击重试只会有一个请求真正跑步骤
        turn = turns.saveAndFlush(turn);
        return execute(turn, userId);
    }

    /**
     * 异步步骤完成后由执行外壳回调：回填这一步的结果，再继续后续步骤。
     */
    public void continuePlan(UUID runId) {
        ToolRun run = runs.load(runId);
        if (run.getSessionId() == null || !run.getStatus().isTerminal()) {
            return;
        }
        for (AgentTurn turn : turns.findBySessionIdOrderByCreatedAtDesc(run.getSessionId())) {
            List<Map<String, Object>> plan = AgentPlan.copy(turn.getPlan());
            Map<String, Object> step = stepOf(plan, runId);
            if (step == null) {
                continue;
            }
            if (turn.getStatus() != RunStatus.running) {
                return;
            }

            if (run.getStatus() == RunStatus.succeeded) {
                step.put("status", AgentPlan.SUCCEEDED);
                turn.setPlan(plan);
                turn.setError(null);
                execute(turns.save(turn), run.getUserId());
            } else {
                step.put("status", AgentPlan.FAILED);
                turn.setPlan(plan);
                turn.setStatus(RunStatus.failed);
                turn.setReply("执行中断，请查看下方未完成的步骤。");
                turn.setError(run.getError() == null || run.getError().isBlank()
                        ? "步骤未完成"
                        : run.getError());
                turns.save(turn);
            }
            return;
        }
    }

    private static Map<String, Object> stepOf(List<Map<String, Object>> plan, UUID runId) {
        String expected = runId.toString();
        for (Map<String, Object> step : plan) {
            Object value = step.get("run_id");
            if (value != null && expected.equals(value.toString())) {
                return step;
            }
        }
        return null;
    }

    private TurnOut execute(AgentTurn turn, UUID userId) {
        return execute(turn, userId, PlanListener.NONE);
    }

    private TurnOut execute(AgentTurn turn, UUID userId, PlanListener listener) {
        List<Map<String, Object>> plan = AgentPlan.copy(turn.getPlan());
        String failure = null;

        for (int index = 0; index < plan.size(); index++) {
            Map<String, Object> step = plan.get(index);
            if (failure != null) {
                break;
            }
            String status = AgentPlan.status(step);
            if (AgentPlan.SUCCEEDED.equals(status) || AgentPlan.CANCELED.equals(status)) {
                continue;
            }

            String tool = String.valueOf(step.get("tool"));
            Map<String, Object> params = params(step);
            listener.phase("正在执行 " + (index + 1) + "/" + plan.size() + "："
                    + registry.labelOf(tool, params));
            step.put("status", AgentPlan.RUNNING);
            turn.setPlan(plan);
            turn.setStatus(RunStatus.running);
            turn = turns.save(turn);

            try {
                if (registry.specOf(tool).queued()) {
                    // 先把 run_id 写进计划再投递，避免 worker 先完成导致续跑找不到步骤
                    ToolInvokeOut prepared = tools.prepareQueued(userId, turn.getSessionId(),
                            new ToolInvokeIn(tool, params));
                    RunOut queued = prepared.run();
                    step.put("run_id", queued.id().toString());
                    step.put("status", queued.status());
                    turn.setPlan(plan);
                    turn.setStatus(RunStatus.running);
                    turn = turns.save(turn);
                    tools.enqueue(queued.id());
                    return TurnOut.of(turn, registry);
                }

                ToolInvokeOut output = tools.invoke(userId, turn.getSessionId(),
                        new ToolInvokeIn(tool, params));
                RunOut run = output.run();
                step.put("run_id", run.id().toString());
                step.put("status", run.status());
                if (!RunStatus.succeeded.name().equals(run.status())) {
                    failure = run.error() == null || run.error().isBlank()
                            ? "步骤未完成"
                            : run.error();
                }
            } catch (QueueException exception) {
                step.put("status", AgentPlan.FAILED);
                failure = exception.getMessage();
            } catch (CanvasToolException | ToolParamException | UnknownToolException exception) {
                step.put("status", AgentPlan.FAILED);
                failure = exception.getMessage();
            } catch (RuntimeException exception) {
                step.put("status", AgentPlan.FAILED);
                failure = "这一步暂时执行不了，请重试";
            }
        }

        turn.setPlan(plan);
        if (failure != null) {
            turn.setStatus(RunStatus.failed);
            turn.setError(failure);
            turn.setReply("执行中断，请查看下方未完成的步骤。");
        } else {
            turn.setStatus(AgentPlan.settle(plan));
            turn.setError(null);
            turn.setReply(completedReply(plan));
        }
        return save(turn);
    }

    /** 完成后把「确认后开始」换成真正做过的事，刷新页面也能看懂这一轮发生了什么。 */
    private String completedReply(List<Map<String, Object>> plan) {
        List<String> labels = plan.stream()
                .filter(step -> AgentPlan.SUCCEEDED.equals(AgentPlan.status(step)))
                .map(step -> registry.labelOf(String.valueOf(step.get("tool")), params(step)))
                .toList();
        return "已完成 " + labels.size() + " 步（" + String.join("、", labels) + "），结果已更新。";
    }

    /**
     * 把当轮选区钉进每个需要遮罩的步骤：第一步执行后 revision 会变，
     * 后续步骤只有靠显式 mask_asset_id 才能继续使用同一块区域。
     */
    private void pinSelection(UUID userId, UUID sessionId, int revision,
                              List<ToolCall> calls) {
        if (calls.isEmpty()) {
            return;
        }
        UUID maskId = selections.pinnedMask(userId, sessionId, revision);
        if (maskId == null) {
            return;
        }
        for (int index = 0; index < calls.size(); index++) {
            ToolCall call = calls.get(index);
            if (!wantsMask(call.tool()) || call.params().containsKey("mask_asset_id")) {
                continue;
            }
            Map<String, Object> params = new LinkedHashMap<>(call.params());
            params.put("mask_asset_id", maskId.toString());
            calls.set(index, new ToolCall(call.tool(), params));
        }
    }

    private boolean wantsMask(String tool) {
        Object properties = registry.specOf(tool).schema().get("properties");
        return properties instanceof Map<?, ?> map && map.containsKey("mask_asset_id");
    }

    private AgentTurn requireTurn(UUID userId, UUID sessionId, UUID turnId) {
        return turns.findByIdAndSessionIdAndUserId(turnId, sessionId, userId)
                .orElseThrow(TurnNotFoundException::new);
    }

    private TurnOut save(AgentTurn turn) {
        return TurnOut.of(turns.save(turn), registry);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> params(Map<String, Object> step) {
        Object raw = step.get("params");
        return raw instanceof Map<?, ?> map
                ? new LinkedHashMap<>((Map<String, Object>) map)
                : Map.of();
    }
}
