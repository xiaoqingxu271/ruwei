package com.lc.aiphotoediting.agent;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MockPlannerTest {

    private final MockPlanner planner = new MockPlanner();

    @Test
    void plansHorizontalFlip() {
        PlanResult result = planner.plan("把画面水平翻转一下", "画布 640×480");

        assertThat(result.calls()).hasSize(1);
        ToolCall call = result.calls().get(0);
        assertThat(call.tool()).isEqualTo("flip_layer");
        assertThat(call.params()).containsEntry("direction", "horizontal");
    }

    @Test
    void splitsCompoundInstructionIntoMultipleSteps() {
        PlanResult result = planner.plan("先水平翻转，再旋转90度", "画布 640×480");

        assertThat(result.calls()).extracting(ToolCall::tool)
                .containsExactly("flip_layer", "rotate_layer");
        assertThat(result.calls().get(0).params()).containsEntry("direction", "horizontal");
        assertThat(result.calls().get(1).params()).containsEntry("rotation", 90.0);
    }

    @Test
    void plansCropByRatio() {
        PlanResult result = planner.plan("裁剪成 4:5", "画布 640×480");

        assertThat(result.calls()).hasSize(1);
        assertThat(result.calls().get(0).tool()).isEqualTo("crop_canvas");
        assertThat(result.calls().get(0).params()).containsEntry("ratio", "4:5");
    }

    @Test
    void plansAdjustFromColorWords() {
        PlanResult result = planner.plan("调色亮一点并提高对比度", "画布 640×480");

        assertThat(result.calls()).extracting(ToolCall::tool).containsExactly("adjust_image");
        assertThat(result.calls().get(0).params())
                .containsEntry("brightness", 0.2)
                .containsEntry("contrast", 0.2);
    }

    @Test
    void plansRemoveBackground() {
        PlanResult result = planner.plan("把这张图去背景", "画布 640×480");

        assertThat(result.calls()).hasSize(1);
        assertThat(result.calls().get(0).tool()).isEqualTo("remove_background");
    }

    @Test
    void plansReplaceBackgroundWithPrompt() {
        PlanResult result = planner.plan("把背景换成海滩", "画布 640×480");

        assertThat(result.calls()).hasSize(1);
        assertThat(result.calls().get(0).tool()).isEqualTo("replace_background");
        assertThat(result.calls().get(0).params()).containsEntry("prompt", "海滩");
    }

    @Test
    void plansExpandAndUpscale() {
        PlanResult expand = planner.plan("扩图到 1:1", "画布 640×480");
        assertThat(expand.calls().get(0).tool()).isEqualTo("expand_canvas");
        assertThat(expand.calls().get(0).params()).containsEntry("ratio", "1:1");

        PlanResult upscale = planner.plan("超分 4 倍", "画布 640×480");
        assertThat(upscale.calls().get(0).tool()).isEqualTo("upscale_image");
        assertThat(upscale.calls().get(0).params()).containsEntry("scale", 4);
    }

    @Test
    void plansEraseAndReplaceRegion() {
        PlanResult erase = planner.plan("消除选中的衣服", "画布 640×480");
        assertThat(erase.calls()).hasSize(1);
        assertThat(erase.calls().get(0).tool()).isEqualTo("erase_region");
        assertThat(erase.calls().get(0).params()).containsEntry("prompt", "选中的衣服");

        PlanResult replace = planner.plan("把衣服替换成红色", "画布 640×480");
        assertThat(replace.calls()).hasSize(1);
        assertThat(replace.calls().get(0).tool()).isEqualTo("replace_region");
        assertThat(replace.calls().get(0).params()).containsEntry("prompt", "红色");
    }

    @Test
    void plansSplitAndPromote() {
        PlanResult split = planner.plan("把商品拆层", "画布 640×480");
        assertThat(split.calls()).extracting(ToolCall::tool).containsExactly("split_layers");

        PlanResult promote = planner.plan("把选中的杯子单独成层", "画布 640×480");
        assertThat(promote.calls()).extracting(ToolCall::tool)
                .containsExactly("promote_object_to_layer");
    }

    @Test
    void refusesToolThatIsNotAvailableYet() {
        PlanResult result = planner.plan("生成一张促销海报", "画布 640×480");

        assertThat(result.calls()).isEmpty();
        assertThat(result.reply()).contains("开发中");
    }

    @Test
    void fallsBackOnUnknownInstruction() {
        PlanResult result = planner.plan("今天天气不错", "画布 640×480");

        assertThat(result.calls()).isEmpty();
        assertThat(result.reply()).isNotBlank();
    }
}
