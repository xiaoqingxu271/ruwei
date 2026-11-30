package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.asset.ImageMeta;
import com.lc.aiphotoediting.asset.ImageProbe;
import com.lc.aiphotoediting.config.ImageWorkGuard;
import com.lc.aiphotoediting.pixels.AdjustParams;
import com.lc.aiphotoediting.pixels.ImagePixels;
import com.lc.aiphotoediting.pixels.MattingService;
import com.lc.aiphotoediting.provider.EditRequest;
import com.lc.aiphotoediting.provider.ImageProvider;
import com.lc.aiphotoediting.ratio.Ratio;
import com.lc.aiphotoediting.ratio.Ratios;
import com.lc.aiphotoediting.tool.ToolException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * 批量处理的纯像素管线：整图进、整图出，不读写画布，也不产生编辑会话。
 * 每一步的输出直接作为下一步的输入，顺序与用户提交的步骤一致。
 */
@Component
public class BatchPipeline {

    private static final String REPLACE_BACKGROUND_PREFIX =
            "只替换背景，保持主体、光线和边缘不变。新背景：";
    private static final String DEFAULT_EXPAND_PROMPT = "自然延伸画面边缘，保持主体完整";

    private final ImageProvider provider;
    private final MattingService matting;
    private final ImageProbe probe;
    private final ImageWorkGuard guard;

    public BatchPipeline(ImageProvider provider, MattingService matting,
                         ImageProbe probe, ImageWorkGuard guard) {
        this.provider = provider;
        this.matting = matting;
        this.probe = probe;
        this.guard = guard;
    }

    public byte[] apply(byte[] input, List<BatchOperation> operations) {
        return apply(input, operations, () -> true);
    }

    /**
     * 每步开始前检查任务是否仍在执行：取消后不再发起下一次模型调用，
     * 最多等当前这一步返回。
     */
    public byte[] apply(byte[] input, List<BatchOperation> operations,
                        BooleanSupplier stillRunning) {
        byte[] current = input;
        for (BatchOperation operation : operations) {
            if (!stillRunning.getAsBoolean()) {
                throw new BatchCanceledException();
            }
            current = applyOne(current, operation);
        }
        return current;
    }

    private byte[] applyOne(byte[] data, BatchOperation operation) {
        return switch (operation.tool()) {
            case BatchTools.REMOVE_BACKGROUND ->
                    guard.run(() -> matting.removeBackground(data));
            case BatchTools.ADJUST_IMAGE ->
                    guard.run(() -> ImagePixels.adjust(data, AdjustParams.from(operation.params())));
            case BatchTools.REPLACE_BACKGROUND -> {
                String prompt = string(operation.params(), "prompt", null);
                if (prompt == null || prompt.isBlank()) {
                    throw new ToolException("换背景需要填写描述");
                }
                yield first(provider.edit(new EditRequest(
                        REPLACE_BACKGROUND_PREFIX + prompt,
                        data, 1, null, null,
                        string(operation.params(), "negative_prompt", null)), null));
            }
            case BatchTools.UPSCALE_IMAGE -> {
                int scale = Math.max(2, Math.min(4,
                        intValue(operation.params(), "scale", 2)));
                yield provider.upscale(data, scale, null);
            }
            case BatchTools.EXPAND_CANVAS -> {
                Ratio ratio = ratioOf(string(operation.params(), "ratio", null));
                int[] size = guard.run(() -> {
                    ImageMeta meta = probe.probeGenerated(data);
                    return Ratios.coverSize(meta.width(), meta.height(), ratio);
                });
                if ((long) size[0] * size[1] > ImageProbe.MAX_OUTPUT_PIXELS) {
                    throw new ToolException("扩图目标尺寸过大，请选择更接近原图的比例");
                }
                yield first(provider.edit(new EditRequest(
                        string(operation.params(), "prompt", DEFAULT_EXPAND_PROMPT),
                        data, 1, size[0], size[1], null), null));
            }
            default -> throw new ToolException("不支持的批量处理步骤：" + operation.tool());
        };
    }

    private static byte[] first(List<byte[]> images) {
        if (images == null || images.isEmpty()) {
            throw new ToolException("模型没有返回图片");
        }
        return images.get(0);
    }

    private static Ratio ratioOf(String value) {
        try {
            return Ratio.fromValue(value);
        } catch (IllegalArgumentException exception) {
            throw new ToolException(exception.getMessage());
        }
    }

    private static String string(java.util.Map<String, Object> params, String key, String fallback) {
        Object value = params.get(key);
        return value == null ? fallback : value.toString();
    }

    private static int intValue(java.util.Map<String, Object> params, String key, int fallback) {
        Object value = params.get(key);
        return value instanceof Number number ? number.intValue() : fallback;
    }
}
