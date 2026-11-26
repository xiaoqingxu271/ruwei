package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.agent.tool.ToolSpec;
import com.lc.aiphotoediting.agent.tool.UnknownToolException;
import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.tool.ToolParamException;
import com.lc.aiphotoediting.tool.ToolParamValidator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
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
            step.put("approved", false);
            steps.add(step);
        }
        return steps;
    }

    /**
     * 计划问题：哪个步骤、为什么。整份计划在落库执行前过一次校验。
     */
    public record Problem(String stepId, String message) {
    }

    /**
     * 把需要审批的步骤置为 waiting；整份计划确认后才执行。
     */
    public static void markApproval(List<Map<String, Object>> steps, ToolRegistry registry) {
        for (Map<String, Object> step : steps) {
            String tool = String.valueOf(step.get("tool"));
            if (registry.specOf(tool).needsApproval()) {
                step.put("status", WAITING);
                step.put("approved", false);
            }
        }
    }

    public static boolean hasWaiting(List<Map<String, Object>> steps) {
        return steps.stream().anyMatch(step -> WAITING.equals(status(step)));
    }

    /**
     * 用户确认计划：待审批步骤转为 pending 并标记已批准。
     */
    public static void approve(List<Map<String, Object>> steps) {
        for (Map<String, Object> step : steps) {
            if (WAITING.equals(status(step))) {
                step.put("status", PENDING);
                step.put("approved", true);
            }
        }
    }

    /**
     * 校验工具、参数、依赖与环；没问题返回 null。
     */
    public static Problem findProblem(List<Map<String, Object>> steps, ToolRegistry registry) {
        if (steps == null || steps.isEmpty()) {
            return new Problem(null, "计划没有可执行的步骤");
        }
        if (steps.size() > MAX_STEPS) {
            return new Problem(null, "计划超过 " + MAX_STEPS + " 步，请拆成多次说明");
        }

        Map<String, Map<String, Object>> byId = new LinkedHashMap<>();
        for (Map<String, Object> step : steps) {
            String id = text(step.get("id"));
            if (id == null || id.isBlank()) {
                return new Problem(null, "计划步骤缺少 id");
            }
            if (byId.putIfAbsent(id, step) != null) {
                return new Problem(id, "步骤 id 重复：" + id);
            }
        }

        for (Map<String, Object> step : steps) {
            String id = text(step.get("id"));
            String tool = text(step.get("tool"));
            try {
                ToolSpec spec = registry.specOf(tool == null ? "" : tool);
                ToolParamValidator.validate(spec, params(step));
            } catch (UnknownToolException | ToolParamException exception) {
                return new Problem(id, exception.getMessage());
            }

            List<String> depends = dependsOn(step);
            if (depends.contains(id)) {
                return new Problem(id, "步骤 " + id + " 不能依赖自身");
            }
            for (String dependency : depends) {
                if (!byId.containsKey(dependency)) {
                    return new Problem(id, "步骤 " + id + " 依赖了不存在的步骤：" + dependency);
                }
            }
        }

        return cycleProblem(steps, byId);
    }

    private static Problem cycleProblem(List<Map<String, Object>> steps,
                                        Map<String, Map<String, Object>> byId) {
        Map<String, Integer> indegree = new LinkedHashMap<>();
        Map<String, List<String>> dependents = new HashMap<>();
        for (String id : byId.keySet()) {
            indegree.put(id, 0);
        }
        for (Map<String, Object> step : steps) {
            String id = text(step.get("id"));
            for (String dependency : dependsOn(step)) {
                indegree.merge(id, 1, Integer::sum);
                dependents.computeIfAbsent(dependency, key -> new ArrayList<>()).add(id);
            }
        }

        Deque<String> ready = new ArrayDeque<>();
        indegree.forEach((id, count) -> {
            if (count == 0) {
                ready.add(id);
            }
        });
        int visited = 0;
        while (!ready.isEmpty()) {
            String id = ready.removeFirst();
            visited++;
            for (String dependent : dependents.getOrDefault(id, List.of())) {
                if (indegree.merge(dependent, -1, Integer::sum) == 0) {
                    ready.add(dependent);
                }
            }
        }
        if (visited == byId.size()) {
            return null;
        }
        String remaining = byId.keySet().stream()
                .filter(id -> indegree.get(id) > 0)
                .collect(Collectors.joining("、"));
        return new Problem(remaining.split("、")[0], "计划存在循环依赖：" + remaining);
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
        // 有计划时统一用服务端中文复述，避免模型输出英文解释或夹带内部参数
        String labels = calls.stream()
                .map(call -> registry.labelOf(call.tool(), call.params()))
                .collect(Collectors.joining("、"));
        return calls.size() > 1
                ? "将按以下步骤执行：" + labels + "。确认后开始。"
                : "好，正在" + labels + "。";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> params(Map<String, Object> step) {
        Object raw = step.get("params");
        return raw instanceof Map<?, ?> map
                ? new LinkedHashMap<>((Map<String, Object>) map)
                : Map.of();
    }

    private static List<String> dependsOn(Map<String, Object> step) {
        Object raw = step.get("depends_on");
        return raw instanceof List<?> list
                ? list.stream().map(String::valueOf).toList()
                : List.of();
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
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
