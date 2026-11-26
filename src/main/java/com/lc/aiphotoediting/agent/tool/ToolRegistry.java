package com.lc.aiphotoediting.agent.tool;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 已注册工具。新增工具只需登记到这里，规划模型与标签同时生效。
 * 本章只登记不依赖外部模型、同步改文档的 9 个工具。
 */
@Component
public class ToolRegistry {

    private final Map<String, ToolSpec> specs;

    public ToolRegistry() {
        Map<String, ToolSpec> registered = new LinkedHashMap<>();
        for (ToolSpec spec : List.of(
                crop(),
                flip(),
                opacity(),
                visible(),
                text(),
                reorder(),
                scale(),
                rotate(),
                move(),
                adjust(),
                removeBackground(),
                replaceBackground(),
                expandCanvas(),
                upscale(),
                eraseRegion(),
                replaceRegion(),
                splitLayers(),
                promoteObject())) {
            registered.put(spec.name(), spec);
        }
        this.specs = Map.copyOf(registered);
    }

    public List<ToolSpec> all() {
        return List.copyOf(specs.values());
    }

    public ToolSpec specOf(String name) {
        ToolSpec spec = specs.get(name);
        if (spec == null) {
            throw new UnknownToolException(name);
        }
        return spec;
    }

    public String labelOf(String name, Map<String, Object> params) {
        ToolSpec spec = specs.get(name);
        return spec == null ? name : spec.labelFor(params);
    }

    private static final String LAYER_DESCRIPTION =
            "要修改的图层 id 或名字。不填则作用在最上层可见图像。";

    private static ToolSpec crop() {
        Map<String, Object> rect = object(Map.of(
                "x", number("左边界，0–1", 0.0, 1.0),
                "y", number("上边界，0–1", 0.0, 1.0),
                "width", number("宽度，0–1", 0.0, 1.0),
                "height", number("高度，0–1", 0.0, 1.0)),
                List.of("x", "y", "width", "height"));
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("ratio", enumeration(
                List.of("1:1", "4:5", "3:4", "9:16", "16:9"), "目标画幅比例，与 rect 二选一"));
        properties.put("rect", rect);
        return new ToolSpec(
                "crop_canvas",
                "裁剪",
                "按比例或归一化矩形裁切画布。只改图层文档，不调用生成模型。",
                object(properties, List.of()),
                null, null, null);
    }

    private static ToolSpec flip() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("direction", enumeration(
                List.of("horizontal", "vertical"), "翻转方向"));
        return new ToolSpec(
                "flip_layer",
                "翻转",
                "水平或垂直翻转指定图层，默认最上层图像。",
                object(properties, List.of("direction")),
                null,
                "direction",
                Map.of("horizontal", "水平翻转", "vertical", "垂直翻转"));
    }

    private static ToolSpec opacity() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("opacity", number("透明度，0 到 1", 0.0, 1.0));
        return new ToolSpec(
                "set_layer_opacity",
                "透明度",
                "设置图层透明度，取值 0 到 1。",
                object(properties, List.of("opacity")),
                null, null, null);
    }

    private static ToolSpec visible() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("visible", bool("true 显示，false 隐藏"));
        return new ToolSpec(
                "set_layer_visible",
                "显隐",
                "显示或隐藏指定图层，不删除内容。",
                object(properties, List.of("visible")),
                null, null, null);
    }

    private static ToolSpec text() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string("要修改的文字图层 id 或名字，不填则改最上层可见文字。"));
        properties.put("text", string("新的文案"));
        properties.put("font_size", number("字号，8–400", 8.0, 400.0));
        properties.put("fill", string("文字颜色，如 #141414"));
        return new ToolSpec(
                "set_layer_text",
                "改文字",
                "修改文字图层的文案，可选字号与颜色。未指定图层时改最上层可见文字。",
                object(properties, List.of("text")),
                null, null, null);
    }

    private static ToolSpec reorder() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("place", enumeration(
                List.of("top", "bottom", "up", "down"), "目标位置"));
        return new ToolSpec(
                "reorder_layer",
                "图层顺序",
                "调整图层前后顺序：top / bottom / up / down。",
                object(properties, List.of("place")),
                null, null, null);
    }

    private static ToolSpec scale() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("factor", number("相对倍率，如 1.2 表示放大 20%", 0.01, 8.0));
        properties.put("scale_x", number("绝对横向缩放", 0.01, 8.0));
        properties.put("scale_y", number("绝对纵向缩放", 0.01, 8.0));
        // x / y 由界面在拖角缩放时回填，不需要模型关心
        properties.put("x", number("拖角后的左上角 x，界面专用", null, null));
        properties.put("y", number("拖角后的左上角 y，界面专用", null, null));
        return new ToolSpec(
                "scale_layer",
                "缩放",
                "缩放指定图层，默认最上层图像。factor 为相对倍率，scale_x / scale_y 为绝对值。",
                object(properties, List.of()),
                java.util.Set.of("x", "y"),
                null, null);
    }

    private static ToolSpec rotate() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("angle", number("相对角度，顺时针为正", -360.0, 360.0));
        properties.put("rotation", number("绝对角度，顺时针为正", -360.0, 360.0));
        return new ToolSpec(
                "rotate_layer",
                "旋转",
                "旋转图层。angle 为相对角度，rotation 为绝对角度，顺时针为正。",
                object(properties, List.of()),
                null, null, null);
    }

    private static ToolSpec move() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("x", number("绝对左上角 x", null, null));
        properties.put("y", number("绝对左上角 y", null, null));
        properties.put("dx", number("相对横向位移", null, null));
        properties.put("dy", number("相对纵向位移", null, null));
        return new ToolSpec(
                "move_layer",
                "移动",
                "移动指定图层。x/y 为绝对坐标，dx/dy 为相对像素位移。默认最上层图像。",
                object(properties, List.of()),
                null, null, null);
    }

    private static ToolSpec adjust() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("brightness", number("亮度，-1 到 1", -1.0, 1.0));
        properties.put("contrast", number("对比度，-1 到 1", -1.0, 1.0));
        properties.put("highlights", number("高光，-1 到 1", -1.0, 1.0));
        properties.put("shadows", number("阴影，-1 到 1", -1.0, 1.0));
        properties.put("temperature", number("色温，-1 到 1，正值偏暖", -1.0, 1.0));
        properties.put("tint", number("色调，-1 到 1，正值偏洋红", -1.0, 1.0));
        properties.put("saturation", number("饱和度，-1 到 1", -1.0, 1.0));
        properties.put("vibrance", number("自然饱和度，-1 到 1", -1.0, 1.0));
        properties.put("sharpness", number("锐化，-1 到 1", -1.0, 1.0));
        properties.put("clarity", number("清晰度，-1 到 1", -1.0, 1.0));
        properties.put("vignette", number("晕影，0 到 1", 0.0, 1.0));
        return new ToolSpec(
                "adjust_image",
                "调色",
                "调整指定图层的亮度、对比度、高光、阴影、色温、色调、饱和度、自然饱和度、"
                        + "锐化、清晰度和晕影。默认最上层图像，参数取值 -1 到 1，晕影为 0 到 1。",
                object(properties, List.of()),
                null, null, null, true, true, false);
    }

    private static ToolSpec removeBackground() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        return new ToolSpec(
                "remove_background",
                "去背景",
                "识别指定图层的主体并去掉背景，默认最上层图像。不要用它来换背景或生成新画面。",
                object(properties, List.of()),
                null, null, null, true, true, false);
    }

    private static ToolSpec replaceBackground() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("prompt", string("新背景描述，如「浅木色桌面，晨光从左侧照入」"));
        properties.put("count", integer("候选数量，1–4，默认 1", 1.0, 4.0));
        properties.put("negative_prompt", string("不希望出现的元素"));
        return new ToolSpec(
                "replace_background",
                "换背景",
                "按文字描述替换背景。未拆层时写回画布；已拆层时拍平生成整图只进图片墙。"
                        + "一次可出 1 到 4 张候选；多于一张时不自动上画布，用户点选图片墙采用。",
                object(properties, List.of("prompt")),
                java.util.Set.of("negative_prompt"),
                null, null, true, true, true);
    }

    private static ToolSpec expandCanvas() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("ratio", enumeration(
                List.of("1:1", "4:5", "3:4", "9:16", "16:9"), "目标画幅比例"));
        properties.put("prompt", string("延伸区域的描述，默认自然补全"));
        return new ToolSpec(
                "expand_canvas",
                "扩图",
                "把当前画布扩展到指定比例，并自然补全新增区域。主体保持完整，不要裁切。",
                object(properties, List.of("ratio")),
                null, null, null, true, true, true);
    }

    private static ToolSpec upscale() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("scale", integer("放大倍数，2–4，默认 2", 2.0, 4.0));
        return new ToolSpec(
                "upscale_image",
                "超分",
                "提高当前画布分辨率。scale 为 2 到 4，默认 2 倍。不要用它换内容或改构图。",
                object(properties, List.of()),
                null, null, null, true, true, false);
    }

    private static ToolSpec eraseRegion() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("prompt", string("要消除的内容，可留空"));
        properties.put("mask_asset_id", string("选区遮罩素材 id，界面自动携带"));
        properties.put("revision", integer("提交选区时的画布修订号，界面自动携带"));
        return new ToolSpec(
                "erase_region",
                "局部消除",
                "消除物体并用周围内容自然填补。有选区时只改选区内；用 layer_id 点名图层时"
                        + "改该层对应区域；两者都有取交集。没有选区时改整层。",
                object(properties, List.of()),
                java.util.Set.of("mask_asset_id", "revision"),
                null, null, true, true, false);
    }

    private static ToolSpec replaceRegion() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("layer_id", string(LAYER_DESCRIPTION));
        properties.put("prompt", string("选区内要改成什么，如「红色棉质衬衫」"));
        properties.put("mask_asset_id", string("选区遮罩素材 id，界面自动携带"));
        properties.put("revision", integer("提交选区时的画布修订号，界面自动携带"));
        return new ToolSpec(
                "replace_region",
                "局部替换",
                "按文字描述替换画面内容，改颜色、换材质都用它。有选区时只改选区内；"
                        + "点名 layer_id 时改该层整层；两者都有取交集。只需描述要改成什么。",
                object(properties, List.of("prompt")),
                java.util.Set.of("mask_asset_id", "revision"),
                null, null, true, true, false);
    }

    private static ToolSpec splitLayers() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("include_text", bool("是否识别文字层；当前版本暂不生成，保留开关"));
        return new ToolSpec(
                "split_layers",
                "拆层",
                "把画面拆成背景和主体两层，之后可以分别移动或调色。已拆过会直接跳过。",
                object(properties, List.of()),
                null, null, null, true, true, false);
    }

    private static ToolSpec promoteObject() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("mask_asset_id", string("选区遮罩素材 id，界面自动携带"));
        properties.put("revision", integer("提交选区时的画布修订号，界面自动携带"));
        properties.put("name", string("新图层名，默认「物体N」"));
        return new ToolSpec(
                "promote_object_to_layer",
                "提升为图层",
                "把当前选区提升为独立图层，原位置用周围背景填补。该物体已是独立图层时跳过。",
                object(properties, List.of()),
                java.util.Set.of("mask_asset_id", "revision"),
                null, null, true, true, false);
    }

    private static Map<String, Object> object(Map<String, Object> properties,
                                              List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        return schema;
    }

    private static Map<String, Object> string(String description) {
        return Map.of("type", "string", "description", description);
    }

    private static Map<String, Object> bool(String description) {
        return Map.of("type", "boolean", "description", description);
    }

    private static Map<String, Object> number(String description, Double minimum, Double maximum) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("type", "number");
        value.put("description", description);
        if (minimum != null) {
            value.put("minimum", minimum);
        }
        if (maximum != null) {
            value.put("maximum", maximum);
        }
        return value;
    }

    private static Map<String, Object> integer(String description, Double minimum, Double maximum) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("type", "integer");
        value.put("description", description);
        value.put("minimum", minimum);
        value.put("maximum", maximum);
        return value;
    }

    private static Map<String, Object> integer(String description) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("type", "integer");
        value.put("description", description);
        return value;
    }

    private static Map<String, Object> enumeration(List<String> values, String description) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("type", "string");
        value.put("description", description);
        value.put("enum", values);
        return value;
    }
}
