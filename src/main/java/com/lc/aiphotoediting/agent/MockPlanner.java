package com.lc.aiphotoediting.agent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 无模型 Key 时的规则规划器。只规划已注册工具，
 * 未实现的能力明确说明，不生成注定失败的计划。
 */
public class MockPlanner implements Planner {

    private static final String FALLBACK = "没太理解这条指令，换个说法或说得更具体一些。";
    private static final String UNAVAILABLE =
            "这个能力还在开发中，先试试翻转、旋转、缩放、透明度、显隐、排序、裁剪、"
                    + "调色、去背景、换背景、扩图或超分。";

    private static final Pattern NUMBER = Pattern.compile("(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern RATIO = Pattern.compile("(\\d{1,2})\\s*:\\s*(\\d{1,2})");
    private static final List<String> FUTURE_WORDS = List.of(
            "营销", "生成", "海报");

    @Override
    public PlanResult plan(String goal, String brief) {
        String text = goal == null ? "" : goal;
        List<ToolCall> calls = new ArrayList<>();
        for (String fragment : text.split("(?:然后|接着|再|，|,|。|;|；)")) {
            ToolCall call = match(fragment.strip());
            if (call != null) {
                calls.add(call);
            }
        }
        if (!calls.isEmpty()) {
            return new PlanResult("", calls);
        }
        boolean future = FUTURE_WORDS.stream().anyMatch(text::contains);
        return new PlanResult(future ? UNAVAILABLE : FALLBACK, List.of());
    }

    private static ToolCall match(String fragment) {
        if (fragment.isBlank()) {
            return null;
        }
        if (fragment.contains("拆层")) {
            return call("split_layers", Map.of());
        }
        if (fragment.contains("提升为图层") || fragment.contains("单独成层")
                || fragment.contains("拆出来") || fragment.contains("抠出来")) {
            return call("promote_object_to_layer", Map.of());
        }
        if (fragment.contains("垂直翻转")) {
            return flip("vertical");
        }
        if (fragment.contains("水平翻转") || fragment.contains("翻转")) {
            return flip("horizontal");
        }
        if (fragment.contains("旋转")) {
            Double angle = firstNumber(fragment);
            return call("rotate_layer", Map.of("rotation", angle == null ? 90.0 : angle));
        }
        if (fragment.contains("缩小")) {
            return call("scale_layer", Map.of("factor", 0.8));
        }
        if (fragment.contains("放大") || fragment.contains("缩放")) {
            return call("scale_layer", Map.of("factor", 1.2));
        }
        if (fragment.contains("半透明")) {
            return call("set_layer_opacity", Map.of("opacity", 0.5));
        }
        if (fragment.contains("透明度")) {
            Double value = firstNumber(fragment);
            double opacity = value == null ? 0.5 : (value > 1 ? value / 100 : value);
            return call("set_layer_opacity", Map.of("opacity", clamp(opacity, 0, 1)));
        }
        if (fragment.contains("隐藏")) {
            return call("set_layer_visible", Map.of("visible", false));
        }
        if (fragment.contains("显示")) {
            return call("set_layer_visible", Map.of("visible", true));
        }
        if (fragment.contains("置顶")) {
            return call("reorder_layer", Map.of("place", "top"));
        }
        if (fragment.contains("置底")) {
            return call("reorder_layer", Map.of("place", "bottom"));
        }
        if (fragment.contains("上移")) {
            return call("reorder_layer", Map.of("place", "up"));
        }
        if (fragment.contains("下移")) {
            return call("reorder_layer", Map.of("place", "down"));
        }
        if (fragment.contains("裁剪")) {
            Matcher matcher = RATIO.matcher(fragment);
            String ratio = matcher.find() ? matcher.group(1) + ":" + matcher.group(2) : "1:1";
            return call("crop_canvas", Map.of("ratio", ratio));
        }
        if (fragment.contains("移动")) {
            return move(fragment);
        }
        if (fragment.contains("去背景") || fragment.contains("抠图") || fragment.contains("抠掉")) {
            return call("remove_background", Map.of());
        }
        if (fragment.contains("换背景")
                || (fragment.contains("背景")
                && (fragment.contains("换成") || fragment.contains("改成")))) {
            return call("replace_background", Map.of("prompt", backgroundPrompt(fragment)));
        }
        if (fragment.contains("消除") || fragment.contains("移除") || fragment.contains("擦除")) {
            String what = regionPrompt(fragment, "消除", "移除", "擦除");
            return what.isEmpty()
                    ? call("erase_region", Map.of())
                    : call("erase_region", Map.of("prompt", what));
        }
        if (!fragment.contains("文字")
                && (fragment.contains("替换") || fragment.contains("换成")
                || fragment.contains("改成"))) {
            String what = regionPrompt(fragment, "替换成", "替换为", "换成", "改成", "替换");
            if (!what.isEmpty()) {
                return call("replace_region", Map.of("prompt", what));
            }
        }
        if (fragment.contains("扩图") || fragment.contains("扩展")) {
            Matcher matcher = RATIO.matcher(fragment);
            String ratio = matcher.find() ? matcher.group(1) + ":" + matcher.group(2) : "16:9";
            return call("expand_canvas", Map.of("ratio", ratio));
        }
        if (fragment.contains("超分")) {
            return call("upscale_image", Map.of("scale", fragment.contains("4") ? 4 : 2));
        }
        if (fragment.contains("调色") || fragment.contains("亮度")
                || fragment.contains("对比度") || fragment.contains("饱和度")) {
            return adjust(fragment);
        }
        if (fragment.contains("文字") && fragment.contains("改成")) {
            String text = fragment.substring(fragment.indexOf("改成") + 2).strip();
            if (!text.isEmpty()) {
                return call("set_layer_text", Map.of("text", text));
            }
        }
        return null;
    }

    private static ToolCall flip(String direction) {
        return call("flip_layer", Map.of("direction", direction));
    }

    private static String regionPrompt(String fragment, String... markers) {
        for (String marker : markers) {
            int index = fragment.indexOf(marker);
            if (index < 0) {
                continue;
            }
            String prompt = fragment.substring(index + marker.length()).strip();
            return prompt.startsWith("成") ? prompt.substring(1).strip() : prompt;
        }
        return "";
    }

    private static String backgroundPrompt(String fragment) {
        int change = fragment.indexOf("换成");
        if (change < 0) {
            change = fragment.indexOf("改成");
        }
        if (change < 0) {
            return "自然简洁的背景";
        }
        String prompt = fragment.substring(change + 2).strip();
        return prompt.isEmpty() ? "自然简洁的背景" : prompt;
    }

    private static ToolCall adjust(String fragment) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (fragment.contains("暗")) {
            params.put("brightness", -0.2);
        } else if (fragment.contains("亮") || fragment.contains("提亮")) {
            params.put("brightness", 0.2);
        }
        if (fragment.contains("对比度")) {
            params.put("contrast", 0.2);
        }
        if (fragment.contains("饱和度")) {
            params.put("saturation", 0.2);
        }
        if (params.isEmpty()) {
            // 只说「调色」时给一个温和的整体提升，避免空操作
            params.put("brightness", 0.1);
            params.put("contrast", 0.1);
        }
        return call("adjust_image", params);
    }

    private static ToolCall move(String fragment) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (fragment.contains("左")) {
            params.put("dx", -20.0);
        } else if (fragment.contains("右")) {
            params.put("dx", 20.0);
        } else if (fragment.contains("上")) {
            params.put("dy", -20.0);
        } else if (fragment.contains("下")) {
            params.put("dy", 20.0);
        }
        return params.isEmpty() ? null : call("move_layer", params);
    }

    private static ToolCall call(String tool, Map<String, Object> params) {
        return new ToolCall(tool, params);
    }

    private static Double firstNumber(String text) {
        Matcher matcher = NUMBER.matcher(text);
        return matcher.find() ? Double.valueOf(matcher.group(1)) : null;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
