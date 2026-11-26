package com.lc.aiphotoediting.tool;

import com.lc.aiphotoediting.agent.tool.ToolSpec;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 按工具 schema 做最小校验：必填、类型、枚举、数值范围。
 * 手写而非引入 JSON Schema 库，只覆盖当前 schema 实际用到的关键字，错误信息保持中文。
 */
public final class ToolParamValidator {

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("layer_id", "图层"),
            Map.entry("prompt", "提示词"),
            Map.entry("negative_prompt", "反向提示词"),
            Map.entry("count", "数量"),
            Map.entry("ratio", "比例"),
            Map.entry("scale", "倍数"),
            Map.entry("direction", "方向"),
            Map.entry("opacity", "透明度"),
            Map.entry("visible", "显隐"),
            Map.entry("text", "文案"),
            Map.entry("font_size", "字号"),
            Map.entry("fill", "颜色"),
            Map.entry("place", "位置"),
            Map.entry("factor", "倍率"),
            Map.entry("scale_x", "横向缩放"),
            Map.entry("scale_y", "纵向缩放"),
            Map.entry("x", "横坐标"),
            Map.entry("y", "纵坐标"),
            Map.entry("dx", "横向位移"),
            Map.entry("dy", "纵向位移"),
            Map.entry("angle", "角度"),
            Map.entry("rotation", "旋转角度"),
            Map.entry("rect", "裁剪区域"),
            Map.entry("include_text", "拆出文字"),
            Map.entry("name", "图层名"),
            Map.entry("width", "宽度"),
            Map.entry("height", "高度"),
            Map.entry("brightness", "亮度"),
            Map.entry("contrast", "对比度"),
            Map.entry("highlights", "高光"),
            Map.entry("shadows", "阴影"),
            Map.entry("temperature", "色温"),
            Map.entry("tint", "色调"),
            Map.entry("saturation", "饱和度"),
            Map.entry("vibrance", "自然饱和度"),
            Map.entry("sharpness", "锐化"),
            Map.entry("clarity", "清晰度"),
            Map.entry("vignette", "晕影"),
            Map.entry("mask_asset_id", "选区"),
            Map.entry("revision", "修订号"));

    private ToolParamValidator() {
    }

    public static void validate(ToolSpec spec, Map<String, Object> params) {
        Map<String, Object> clean = params == null ? Map.of() : params;
        validateObject(spec.schema(), clean, "");
    }

    @SuppressWarnings("unchecked")
    private static void validateObject(Map<String, Object> schema,
                                       Map<?, ?> values, String prefix) {
        if (schema.get("properties") instanceof Map<?, ?> rawProperties) {
            for (Map.Entry<?, ?> entry : rawProperties.entrySet()) {
                String name = String.valueOf(entry.getKey());
                if (!(entry.getValue() instanceof Map<?, ?> rawProperty)) {
                    continue;
                }
                Object value = values.get(name);
                if (value == null) {
                    continue;
                }
                validateValue(path(prefix, name), value,
                        (Map<String, Object>) rawProperty);
            }
        }

        if (schema.get("required") instanceof List<?> required) {
            for (Object name : required) {
                String key = String.valueOf(name);
                Object value = values.get(key);
                if (value == null || (value instanceof String text && text.isBlank())) {
                    throw new ToolParamException("缺少参数：" + label(path(prefix, key)));
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void validateValue(String path, Object value, Map<String, Object> schema) {
        Object type = schema.get("type");
        if (type == null) {
            return;
        }
        switch (String.valueOf(type)) {
            case "string" -> validateString(path, value, schema);
            case "number" -> validateNumber(path, value, schema, false);
            case "integer" -> validateNumber(path, value, schema, true);
            case "boolean" -> {
                if (!(value instanceof Boolean)) {
                    throw new ToolParamException("参数「" + label(path) + "」应为 true 或 false");
                }
            }
            case "object" -> {
                if (!(value instanceof Map<?, ?> map)) {
                    throw new ToolParamException("参数「" + label(path) + "」格式不正确");
                }
                validateObject(schema, map, path);
            }
            case "array" -> {
                if (!(value instanceof List<?>)) {
                    throw new ToolParamException("参数「" + label(path) + "」应为列表");
                }
            }
            default -> {
                // 当前 schema 不会出现其他类型，保持宽松
            }
        }
    }

    private static void validateString(String path, Object value, Map<String, Object> schema) {
        if (!(value instanceof String text)) {
            throw new ToolParamException("参数「" + label(path) + "」应为文本");
        }
        if (schema.get("enum") instanceof List<?> options && !options.isEmpty()) {
            if (options.stream().noneMatch(option -> option.toString().equals(text))) {
                if ("ratio".equals(lastSegment(path))) {
                    throw new ToolParamException("不支持的画幅比例：" + text);
                }
                throw new ToolParamException("参数「" + label(path) + "」只能取 "
                        + String.join("、", options.stream().map(String::valueOf).toList()));
            }
        }
    }

    private static void validateNumber(String path, Object value, Map<String, Object> schema,
                                       boolean integer) {
        double number;
        if (value instanceof Number raw) {
            number = raw.doubleValue();
        } else if (value instanceof String text) {
            try {
                number = Double.parseDouble(text.strip());
            } catch (NumberFormatException exception) {
                throw new ToolParamException("参数「" + label(path) + "」应为数字");
            }
        } else {
            throw new ToolParamException("参数「" + label(path) + "」应为数字");
        }

        if (!Double.isFinite(number)) {
            throw new ToolParamException("参数「" + label(path) + "」应为数字");
        }
        if (integer && number != Math.rint(number)) {
            throw new ToolParamException("参数「" + label(path) + "」应为整数");
        }
        Object minimum = schema.get("minimum");
        Object maximum = schema.get("maximum");
        if (minimum instanceof Number min && number < min.doubleValue()) {
            throw new ToolParamException(rangeMessage(path, minimum, maximum));
        }
        if (maximum instanceof Number max && number > max.doubleValue()) {
            throw new ToolParamException(rangeMessage(path, minimum, maximum));
        }
    }

    private static String rangeMessage(String path, Object minimum, Object maximum) {
        String label = label(path);
        if (minimum != null && maximum != null) {
            return "参数「" + label + "」需在 " + format(minimum) + " 到 " + format(maximum) + " 之间";
        }
        if (minimum != null) {
            return "参数「" + label + "」不能小于 " + format(minimum);
        }
        return "参数「" + label + "」不能大于 " + format(maximum);
    }

    private static String format(Object value) {
        double number = ((Number) value).doubleValue();
        return number == Math.rint(number) ? String.valueOf((long) number) : String.valueOf(number);
    }

    private static String path(String prefix, String name) {
        return prefix.isEmpty() ? name : prefix + "." + name;
    }

    private static String lastSegment(String path) {
        int index = path.lastIndexOf('.');
        return index < 0 ? path : path.substring(index + 1);
    }

    private static String label(String path) {
        return Arrays.stream(path.split("\\."))
                .map(segment -> LABELS.getOrDefault(segment, segment))
                .reduce((left, right) -> left + "." + right)
                .orElse(path);
    }
}
