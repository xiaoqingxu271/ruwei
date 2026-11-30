package com.lc.aiphotoediting.batch;

import java.util.List;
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

    private BatchTools() {
    }

    public static List<String> formats() {
        return List.of(BatchEncoder.PNG, BatchEncoder.JPG);
    }
}
