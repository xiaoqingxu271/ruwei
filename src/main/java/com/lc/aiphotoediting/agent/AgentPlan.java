package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.run.RunStatus;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 计划的装配、状态汇总与中文复述。plan 以 {@code List<Map>} 整份存 JSON。
 */
public final class AgentPlan {

    public static final int MAX_STEPS = 8;

    public static final String PENDING = "pending";
    public static final String WAITING = "waiting";
    public static final String RUNNING = "running";
    public static final String SUCCEEDED = "succeeded";
    public static final String FAILED = "failed";
    public static final String CANCELED = "canceled";

    private static final Set<String> OPEN = Set.of(PENDING, WAITING, RUNNING, "queued");
    private static final String FALLBACK = "没太理解这条指令，换个说法或说得更具体一些。";
    private static final int REFUSAL_LIMIT = 60;

    private AgentPlan() {
    }

    /**
     * 按模型给出的调用顺序装配步骤；后一步默认依赖前一步。
     */
    public static List<Map<String, Object>> assemble(List<ToolCall> calls) {
        if (calls.size() > MAX_STEPS) {
            throw new IllegalArgumentException("计划超过 " + MAX_STEPS + " 步，请拆成多次说明");
        }
        List<Map<String, Object>> steps = new ArrayList<>(calls.size());
        for (int index = 0; index < calls.size(); index++) {
            ToolCall call = calls.get(index);
            Map<String, Object> step = new LinkedHashMap<>();
            step.put("id", "s" + (index + 1));
            step.put("tool", call.tool());
            step.put("params", call.params());
            step.put("depends_on", index == 0
                    ? List.of()
                    : List.of("s" + index));
            step.put("run_id", null);
            step.put("status", PENDING);
            steps.add(step);
        }
        return steps;
    }

    public static List<Map<String, Object>> copy(List<Map<String, Object>> steps) {
        List<Map<String, Object>> copy = new ArrayList<>(steps == null ? 0 : steps.size());
        if (steps != null) {
            for (Map<String, Object> step : steps) {
                copy.add(new LinkedHashMap<>(step));
            }
        }
        return copy;
    }

    public static String status(Map<String, Object> step) {
        Object value = step.get("status");
        return value == null ? PENDING : value.toString();
    }

    /**
     * 根据步骤状态汇总整轮状态。
     */
    public static RunStatus settle(List<Map<String, Object>> steps) {
        if (steps.isEmpty()) {
            return RunStatus.succeeded;
        }
        boolean failed = false;
        boolean canceled = false;
        for (Map<String, Object> step : steps) {
            String status = status(step);
            if (OPEN.contains(status)) {
                return RunStatus.running;
            }
            failed |= FAILED.equals(status);
            canceled |= CANCELED.equals(status);
        }
        if (failed) {
            return RunStatus.failed;
        }
        return canceled ? RunStatus.canceled : RunStatus.succeeded;
    }

    public static void cancelRemaining(List<Map<String, Object>> steps) {
        for (Map<String, Object> step : steps) {
            String status = status(step);
            if (PENDING.equals(status) || WAITING.equals(status)) {
                step.put("status", CANCELED);
            }
        }
    }

    /**
     * 有计划就按步骤说话；没计划才用兜底或截成一句拒绝。
     */
    public static String spoken(String reply, List<ToolCall> calls, ToolRegistry registry) {
        String text = reply == null ? "" : reply.strip();
        if (calls.isEmpty()) {
            return text.isEmpty() ? FALLBACK : oneSentence(text);
        }
        if (!text.isEmpty() && !FALLBACK.equals(text)) {
            return text;
        }
        String labels = calls.stream()
                .map(call -> registry.labelOf(call.tool(), call.params()))
                .collect(Collectors.joining("、"));
        return calls.size() > 1
                ? "将按以下步骤执行：" + labels + "。确认后开始。"
                : "好，正在" + labels + "。";
    }

    private static String oneSentence(String text) {
        for (String separator : new String[]{"。", "！", "？", "\n"}) {
            int index = text.indexOf(separator);
            if (index > 0 && !text.substring(0, index).isBlank()) {
                return text.substring(0, index).strip() + (separator.equals("\n") ? "。" : separator);
            }
        }
        if (text.length() > REFUSAL_LIMIT) {
            return text.substring(0, REFUSAL_LIMIT).strip() + "…";
        }
        return text;
    }
}
