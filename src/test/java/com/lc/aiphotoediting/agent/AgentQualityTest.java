package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.tool.ToolParamValidator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Agent 质量评测：固定指令集断言工具序列与参数合法性。
 * 只用 Mock 规划器与工具注册表，不请求外部模型，可直接进 CI。
 */
class AgentQualityTest {

    private final MockPlanner planner = new MockPlanner();
    private final ToolRegistry registry = new ToolRegistry();

    @Test
    void plansExpectedToolSequences() {
        assertTools("把商品拆层", "split_layers");
        assertTools("把背景换成海滩", "replace_background");
        assertTools("消除选中的杯子", "erase_region");
        assertTools("先水平翻转，再旋转90度", "flip_layer", "rotate_layer");
        assertTools("先调色再换背景", "adjust_image", "replace_background");
    }

    @Test
    void plannedParamsAlwaysPassSchemaValidation() {
        List.of(
                "把商品拆层",
                "把背景换成海滩",
                "消除选中的杯子",
                "先水平翻转，再旋转90度",
                "先调色再换背景",
                "调色亮一点并提高对比度",
                "超分 4 倍",
                "裁剪成 4:5")
                .forEach(this::assertPlanValid);
    }

    @Test
    void keyParamsMatchTheInstruction() {
        PlanResult background = planner.plan("把背景换成海滩", "");
        assertThat(background.calls().get(0).params()).containsEntry("prompt", "海滩");

        PlanResult rotate = planner.plan("先水平翻转，再旋转90度", "");
        assertThat(rotate.calls().get(1).params()).containsEntry("rotation", 90.0);

        PlanResult erase = planner.plan("消除选中的杯子", "");
        assertThat(erase.calls().get(0).params()).containsEntry("prompt", "选中的杯子");
    }

    @Test
    void refusesUnsupportedAndAmbiguousInstructions() {
        PlanResult poster = planner.plan("生成一张促销海报", "");
        assertThat(poster.calls()).isEmpty();
        assertThat(poster.reply()).contains("开发中");

        PlanResult vague = planner.plan("今天天气不错", "");
        assertThat(vague.calls()).isEmpty();
        assertThat(vague.reply()).isNotBlank();
    }

    private void assertTools(String instruction, String... expected) {
        PlanResult result = planner.plan(instruction, "");
        assertThat(result.calls()).extracting(ToolCall::tool).containsExactly(expected);
    }

    private void assertPlanValid(String instruction) {
        PlanResult result = planner.plan(instruction, "");
        assertThat(result.calls()).as(instruction).isNotEmpty();
        result.calls().forEach(call ->
                ToolParamValidator.validate(registry.specOf(call.tool()), call.params()));

        List<java.util.Map<String, Object>> steps = AgentPlan.assemble(result.calls());
        assertThat(AgentPlan.findProblem(steps, registry)).as(instruction).isNull();
    }
}
