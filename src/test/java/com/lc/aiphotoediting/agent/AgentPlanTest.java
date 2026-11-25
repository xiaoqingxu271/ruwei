package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AgentPlanTest {

    private final ToolRegistry registry = new ToolRegistry();

    @Test
    void usesServerReplyInsteadOfModelExplanation() {
        PlanResult result = new PlanResult("I will flip the image now.",
                List.of(new ToolCall("flip_layer", Map.of("direction", "horizontal"))));

        String reply = AgentPlan.spoken(result.reply(), result.calls(), registry);

        assertThat(reply).isEqualTo("好，正在水平翻转。");
    }

    @Test
    void summarizesMultipleStepsInChinese() {
        List<ToolCall> calls = List.of(
                new ToolCall("flip_layer", Map.of("direction", "horizontal")),
                new ToolCall("rotate_layer", Map.of("rotation", 90.0)));

        String reply = AgentPlan.spoken("Sure, I'll do both.", calls, registry);

        assertThat(reply).isEqualTo("将按以下步骤执行：水平翻转、旋转。确认后开始。");
    }
}
