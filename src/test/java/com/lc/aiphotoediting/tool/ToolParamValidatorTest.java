package com.lc.aiphotoediting.tool;

import com.lc.aiphotoediting.agent.tool.ToolSpec;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ToolParamValidatorTest {

    @Test
    void reportsMissingRequiredParamInChinese() {
        ToolSpec spec = spec(Map.of(
                "prompt", Map.of("type", "string", "description", "提示词")),
                List.of("prompt"));

        assertThatThrownBy(() -> ToolParamValidator.validate(spec, Map.of()))
                .isInstanceOf(ToolParamException.class)
                .hasMessage("缺少参数：提示词");
    }

    @Test
    void rejectsWrongValueType() {
        ToolSpec spec = spec(Map.of(
                "prompt", Map.of("type", "string", "description", "提示词")),
                List.of("prompt"));

        assertThatThrownBy(() -> ToolParamValidator.validate(spec, Map.of("prompt", 12)))
                .isInstanceOf(ToolParamException.class)
                .hasMessage("参数「提示词」应为文本");
    }

    @Test
    void reportsUnsupportedRatioLikeTheCanvasTool() {
        ToolSpec spec = spec(Map.of(
                "ratio", Map.of("type", "string", "enum", List.of("1:1", "4:5"))),
                List.of("ratio"));

        assertThatThrownBy(() -> ToolParamValidator.validate(spec, Map.of("ratio", "99:99")))
                .isInstanceOf(ToolParamException.class)
                .hasMessage("不支持的画幅比例：99:99");
    }

    @Test
    void reportsEnumOptions() {
        ToolSpec spec = spec(Map.of(
                "direction", Map.of("type", "string", "enum", List.of("horizontal", "vertical"))),
                List.of("direction"));

        assertThatThrownBy(() -> ToolParamValidator.validate(spec, Map.of("direction", "diagonal")))
                .isInstanceOf(ToolParamException.class)
                .hasMessage("参数「方向」只能取 horizontal、vertical");
    }

    @Test
    void reportsNumericRange() {
        ToolSpec spec = spec(Map.of(
                "count", Map.of("type", "integer", "minimum", 1, "maximum", 4)),
                List.of());

        assertThatThrownBy(() -> ToolParamValidator.validate(spec, Map.of("count", 5)))
                .isInstanceOf(ToolParamException.class)
                .hasMessage("参数「数量」需在 1 到 4 之间");
    }

    @Test
    void rejectsFractionalInteger() {
        ToolSpec spec = spec(Map.of(
                "scale", Map.of("type", "integer", "minimum", 2, "maximum", 4)),
                List.of());

        assertThatThrownBy(() -> ToolParamValidator.validate(spec, Map.of("scale", 2.5)))
                .isInstanceOf(ToolParamException.class)
                .hasMessage("参数「倍数」应为整数");
    }

    @Test
    void validatesNestedObject() {
        Map<String, Object> rect = new LinkedHashMap<>();
        rect.put("type", "object");
        rect.put("properties", Map.of(
                "x", Map.of("type", "number"),
                "y", Map.of("type", "number"),
                "width", Map.of("type", "number"),
                "height", Map.of("type", "number")));
        rect.put("required", List.of("x", "y", "width", "height"));
        ToolSpec spec = spec(Map.of("rect", rect), List.of());

        assertThatThrownBy(() -> ToolParamValidator.validate(spec,
                Map.of("rect", Map.of("y", 0, "width", 1, "height", 1))))
                .isInstanceOf(ToolParamException.class)
                .hasMessage("缺少参数：裁剪区域.横坐标");
    }

    @Test
    void acceptsNumericStringsFromModels() {
        ToolSpec spec = spec(Map.of(
                "brightness", Map.of("type", "number", "minimum", -1, "maximum", 1)),
                List.of());

        assertThatCode(() -> ToolParamValidator.validate(spec, Map.of("brightness", "0.2")))
                .doesNotThrowAnyException();
    }

    @Test
    void ignoresUnknownParams() {
        ToolSpec spec = spec(Map.of(
                "text", Map.of("type", "string")), List.of("text"));

        assertThatCode(() -> ToolParamValidator.validate(spec,
                Map.of("text", "你好", "unexpected", 1)))
                .doesNotThrowAnyException();
    }

    private static ToolSpec spec(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        return new ToolSpec("test_tool", "测试", "测试工具", schema,
                null, null, null, false, true, false);
    }
}
