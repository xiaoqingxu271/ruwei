package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.provider.EditRequest;
import com.lc.aiphotoediting.provider.ImageProvider;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.selection.MaskOps;
import com.lc.aiphotoediting.session.SelectionService;
import com.lc.aiphotoediting.session.SessionService;
import com.lc.aiphotoediting.tool.ToolException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;

/**
 * 局部消除与局部替换共用同一条管线：
 * 解析图层 × 选区 → 模型改整层 → 只把遮罩内结果合成回图层。
 */
@Component
class RegionEditSupport {

    private final SessionService sessions;
    private final SelectionService selections;
    private final LayerSource source;
    private final ImageProvider provider;
    private final AssetService assets;
    private final ObjectMapper objectMapper;
    private final ToolRunService runs;

    RegionEditSupport(SessionService sessions, SelectionService selections,
                      LayerSource source, ImageProvider provider, AssetService assets,
                      ObjectMapper objectMapper, ToolRunService runs) {
        this.sessions = sessions;
        this.selections = selections;
        this.source = source;
        this.provider = provider;
        this.assets = assets;
        this.objectMapper = objectMapper;
        this.runs = runs;
    }

    Map<String, Object> edit(ToolRun run, String scopedPrompt, String wholePrompt,
                             boolean erase) {
        if (run.getSessionId() == null) {
            throw new ToolException("此工具需要在编辑会话中使用");
        }
        LayerDocument document = sessions.document(run.getUserId(), run.getSessionId());
        byte[] maskPng = selections.maskForTool(run, document);
        BufferedImage canvasMask = maskPng == null ? null : MaskOps.fromOverlay(maskPng);

        String layerRef = HandlerParams.string(run.getParams(), "layer_id", null);
        Layer target;
        if (layerRef != null && !layerRef.isBlank()) {
            target = LayerTargets.resolveImage(document, layerRef);
        } else if (canvasMask != null) {
            target = LayerTargets.underMask(document, canvasMask);
        } else {
            target = LayerTargets.topImage(document);
        }

        runs.report(run.getId(), 15, "读取图层", null);
        byte[] original = source.read(run.getUserId(), target);
        BufferedImage layerMask;
        if (canvasMask != null) {
            layerMask = MaskOps.forLayer(canvasMask,
                    (int) Math.round(target.transform().x()),
                    (int) Math.round(target.transform().y()),
                    target.width(), target.height());
            if (MaskOps.isEmpty(layerMask)) {
                throw new ToolException("选区没有覆盖到该图层");
            }
            if (erase) {
                layerMask = MaskOps.dilate(layerMask, 3);
            }
        } else {
            layerMask = MaskOps.alphaMask(original);
            if (MaskOps.isEmpty(layerMask)) {
                throw new ToolException("该图层没有可处理的图像");
            }
        }

        runs.report(run.getId(), 30, "局部生成", null);
        List<byte[]> edited = provider.edit(
                new EditRequest(canvasMask == null ? wholePrompt : scopedPrompt,
                        original, 1, null, null, null),
                (percent, stage) -> runs.report(run.getId(), scaled(percent), stage, null));
        if (edited.isEmpty()) {
            throw new ToolException("模型没有返回图片");
        }

        runs.report(run.getId(), 85, "合并结果", null);
        byte[] output = MaskOps.png(
                MaskOps.applyMasked(original, edited.get(0), layerMask, 1));
        Map<String, Object> result = LayerWriteback.image(
                run, document, target, output, AssetKind.generated, assets, objectMapper);
        selections.clear(run.getUserId(), run.getSessionId());
        return result;
    }

    private static int scaled(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        return 30 + Math.round(clamped * 55 / 100f);
    }
}
