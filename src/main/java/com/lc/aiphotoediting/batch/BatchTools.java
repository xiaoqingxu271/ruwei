package com.lc.aiphotoediting.batch;

import java.util.Map;
import java.util.Set;

/**
 * 批量处理第一版支持的 5 种操作。投放尺寸（prepare_delivery_sizes）留到第二阶段，
 * 创建任务时拒绝未列出的工具。
 */
public final class BatchTools {

    public static final String REMOVE_BACKGROUND = "remove_background";
    public static final String REPLACE_BACKGROUND = "replace_background";
    public static final String ADJUST_IMAGE = "adjust_image";
    public static final String UPSCALE_IMAGE = "upscale_image";
    public static final String EXPAND_CANVAS = "expand_canvas";

    public static final String TOOL = "batch_process";

    public static final Set<String> ALLOWED = Set.of(
            REMOVE_BACKGROUND, REPLACE_BACKGROUND, ADJUST_IMAGE, UPSCALE_IMAGE, EXPAND_CANVAS);

    /** 编辑会话专用参数，批量任务不接受：没有画布与选区。 */
    public static final Set<String> SESSION_ONLY_PARAMS = Set.of(
            "layer_id", "mask_asset_id", "revision", "image_asset_id");

    private static final Map<String, String> LABELS = Map.of(
            REMOVE_BACKGROUND, "去背景",
            REPLACE_BACKGROUND, "换背景",
            ADJUST_IMAGE, "调色",
            UPSCALE_IMAGE, "超分",
            EXPAND_CANVAS, "扩图");

    private BatchTools() {
    }

    /** 进度文案用的中文步骤名；未知工具退回原始 id。 */
    public static String label(String tool) {
        return LABELS.getOrDefault(tool, tool);
    }
}
