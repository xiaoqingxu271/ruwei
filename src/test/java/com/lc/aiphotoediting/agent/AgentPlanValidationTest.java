package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计划在落库执行前整体校验：步数、id、工具、参数、依赖与环。
 */
class AgentPlanValidationTest {

    private final ToolRegistry registry = new ToolRegistry();

    @Test
    void acceptsAssembledLinearPlan() {
        List<ToolCall> calls = List.of(
                new ToolCall("flip_layer", Map.of("direction", "horizontal")),
                new ToolCall("rotate_layer", Map.of("rotation", 90)));

        List<Map<String, Object>> steps = AgentPlan.assemble(calls);

        assertThat(AgentPlan.findProblem(steps, registry)).isNull();
    }

    @Test
    void rejectsTooManySteps() {
        List<Map<String, Object>> steps = new ArrayList<>();
        for (int index = 1; index <= AgentPlan.MAX_STEPS + 1; index++) {
            steps.add(step("s" + index, "flip_layer", Map.of("direction", "horizontal")));
        }

        AgentPlan.Problem problem = AgentPlan.findProblem(steps, registry);

        assertThat(problem).isNotNull();
        assertThat(problem.message()).contains("超过 " + AgentPlan.MAX_STEPS + " 步");
    }

    @Test
    void rejectsDuplicateStepId() {
        List<Map<String, Object>> steps = List.of(
                step("s1", "flip_layer", Map.of("direction", "horizontal")),
                step("s1", "flip_layer", Map.of("direction", "vertical")));

        AgentPlan.Problem problem = AgentPlan.findProblem(steps, registry);

        assertThat(problem).isNotNull();
        assertThat(problem.message()).contains("步骤 id").contains("s1");
    }

    @Test
    void rejectsUnknownTool() {
        List<Map<String, Object>> steps = List.of(step("s1", "nope", Map.of()));

        AgentPlan.Problem problem = AgentPlan.findProblem(steps, registry);

        assertThat(problem).isNotNull();
        assertThat(problem.stepId()).isEqualTo("s1");
        assertThat(problem.message()).contains("未知的工具：nope");
    }

    @Test
    void rejectsInvalidParamsWithSchemaMessage() {
        List<Map<String, Object>> steps = List.of(
                step("s1", "crop_canvas", Map.of("ratio", "99:99")));

        AgentPlan.Problem problem = AgentPlan.findProblem(steps, registry);

        assertThat(problem).isNotNull();
        assertThat(problem.stepId()).isEqualTo("s1");
        assertThat(problem.message()).contains("不支持的画幅比例：99:99");
    }

    @Test
    void rejectsMissingDependency() {
        Map<String, Object> step = step("s2", "rotate_layer", Map.of("rotation", 90));
        step.put("depends_on", List.of("s9"));

        AgentPlan.Problem problem = AgentPlan.findProblem(List.of(step), registry);

        assertThat(problem).isNotNull();
        assertThat(problem.stepId()).isEqualTo("s2");
        assertThat(problem.message()).contains("不存在的步骤：s9");
    }

    @Test
    void rejectsSelfDependency() {
        Map<String, Object> step = step("s1", "rotate_layer", Map.of("rotation", 90));
        step.put("depends_on", List.of("s1"));

        AgentPlan.Problem problem = AgentPlan.findProblem(List.of(step), registry);

        assertThat(problem).isNotNull();
        assertThat(problem.message()).contains("不能依赖自身");
    }

    @Test
    void detectsCycle() {
        Map<String, Object> first = step("s1", "rotate_layer", Map.of("rotation", 90));
        Map<String, Object> second = step("s2", "flip_layer", Map.of("direction", "horizontal"));
        first.put("depends_on", List.of("s2"));
        second.put("depends_on", List.of("s1"));

        AgentPlan.Problem problem = AgentPlan.findProblem(List.of(first, second), registry);

        assertThat(problem).isNotNull();
        assertThat(problem.message()).contains("循环依赖");
    }

    private static Map<String, Object> step(String id, String tool, Map<String, Object> params) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("id", id);
        step.put("tool", tool);
        step.put("params", params);
        step.put("depends_on", List.of());
        step.put("run_id", null);
        step.put("status", AgentPlan.PENDING);
        return step;
    }
}
