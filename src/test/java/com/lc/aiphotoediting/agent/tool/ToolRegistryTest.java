package com.lc.aiphotoediting.agent.tool;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ToolRegistryTest {

    private final ToolRegistry registry = new ToolRegistry();

    @Test
    void registersDocumentPixelAndAiTools() {
        assertThat(registry.all()).extracting(ToolSpec::name).containsExactlyInAnyOrder(
                "move_layer", "scale_layer", "rotate_layer", "flip_layer",
                "set_layer_opacity", "set_layer_visible", "set_layer_text",
                "reorder_layer", "crop_canvas", "adjust_image", "remove_background",
                "replace_background", "expand_canvas", "upscale_image",
                "erase_region", "replace_region", "split_layers",
                "promote_object_to_layer");
    }

    @Test
    void marksAsyncToolsAsQueuedAndSessionBound() {
        assertThat(registry.specOf("adjust_image").queued()).isTrue();
        assertThat(registry.specOf("adjust_image").sessionRequired()).isTrue();
        assertThat(registry.specOf("adjust_image").needsApproval()).isFalse();
        assertThat(registry.specOf("remove_background").queued()).isTrue();
        assertThat(registry.specOf("replace_background").needsApproval()).isTrue();
        assertThat(registry.specOf("expand_canvas").needsApproval()).isTrue();
        assertThat(registry.specOf("upscale_image").needsApproval()).isFalse();
        assertThat(registry.specOf("erase_region").queued()).isTrue();
        assertThat(registry.specOf("replace_region").queued()).isTrue();
        assertThat(registry.specOf("replace_region").agentHidden())
                .contains("mask_asset_id", "revision");
        assertThat(registry.specOf("split_layers").queued()).isTrue();
        assertThat(registry.specOf("split_layers").sessionRequired()).isTrue();
        assertThat(registry.specOf("promote_object_to_layer").queued()).isTrue();
        assertThat(registry.specOf("promote_object_to_layer").agentHidden())
                .contains("mask_asset_id", "revision");
        assertThat(registry.specOf("flip_layer").queued()).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void hidesPlacementParamsFromAgentSchema() {
        Map<String, Object> schema = registry.specOf("scale_layer").agentSchema();
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");

        assertThat(properties).containsKeys("layer_id", "factor", "scale_x", "scale_y");
        assertThat(properties).doesNotContainKeys("x", "y");
    }

    @Test
    void labelsFlipByDirection() {
        assertThat(registry.labelOf("flip_layer", Map.of("direction", "horizontal")))
                .isEqualTo("水平翻转");
        assertThat(registry.labelOf("flip_layer", Map.of("direction", "vertical")))
                .isEqualTo("垂直翻转");
        assertThat(registry.labelOf("crop_canvas", Map.of())).isEqualTo("裁剪");
    }

    @Test
    void rejectsUnknownTool() {
        assertThatThrownBy(() -> registry.specOf("nope"))
                .isInstanceOf(UnknownToolException.class)
                .hasMessage("未知的工具：nope");
    }
}
