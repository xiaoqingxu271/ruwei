package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.pixels.SplitPixels;
import com.lc.aiphotoediting.provider.EditRequest;
import com.lc.aiphotoediting.provider.ImageProvider;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.selection.MaskOps;
import com.lc.aiphotoediting.tool.ToolException;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;
import java.util.List;

/**
 * 背景挖洞修复：先外扩遮罩，再用边界颜色把洞抹平，模型只修洞内。
 * 拆层和提升物体共用同一条管线。
 */
@Component
class HoleFiller {

    private static final String RECONSTRUCT =
            "画面中已有一块被修补过的区域。只把这块修补处修得和周围景物衔接自然，"
                    + "不要新增人物、动物或物体，也不要改变未修补的部分。";

    private final ImageProvider provider;
    private final ToolRunService runs;

    HoleFiller(ImageProvider provider, ToolRunService runs) {
        this.provider = provider;
        this.runs = runs;
    }

    /**
     * @param from 模型进度映射到任务进度的起点
     * @param to   模型进度映射到任务进度的终点
     */
    byte[] fill(ToolRun run, byte[] source, BufferedImage mask, int from, int to) {
        BufferedImage hole = SplitPixels.expand(mask);
        byte[] prepared = SplitPixels.fillBackground(source, hole);

        List<byte[]> edited = provider.edit(
                new EditRequest(RECONSTRUCT, prepared, 1, null, null, null),
                (percent, stage) -> runs.report(run.getId(), scaled(percent, from, to), stage, null));
        if (edited.isEmpty()) {
            throw new ToolException("模型没有返回图片");
        }
        return MaskOps.png(MaskOps.applyMasked(prepared, edited.get(0), hole, 1));
    }

    private static int scaled(int percent, int from, int to) {
        int clamped = Math.max(0, Math.min(100, percent));
        return from + Math.round(clamped * (to - from) / 100f);
    }
}
