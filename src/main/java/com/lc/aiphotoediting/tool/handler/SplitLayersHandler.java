package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.canvas.SplitLayers;
import com.lc.aiphotoediting.pixels.MattingService;
import com.lc.aiphotoediting.pixels.SplitPixels;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.selection.MaskOps;
import com.lc.aiphotoediting.session.SelectionService;
import com.lc.aiphotoediting.session.SessionService;
import com.lc.aiphotoediting.tool.ToolException;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一键拆层：拍平画布 → 抠主体 → 挖洞并修复背景 → 写回背景层与主体层。
 * 已拆过直接返回当前文档，保证幂等。OCR 文字层按教程留到后续版本。
 */
@Component
public class SplitLayersHandler implements ToolHandler {

    public static final String TOOL = "split_layers";

    private final SessionService sessions;
    private final SelectionService selections;
    private final SessionFlattener flattener;
    private final MattingService matting;
    private final HoleFiller holes;
    private final AssetService assets;
    private final ObjectMapper objectMapper;
    private final ToolRunService runs;

    public SplitLayersHandler(SessionService sessions, SelectionService selections,
                              SessionFlattener flattener, MattingService matting,
                              HoleFiller holes, AssetService assets,
                              ObjectMapper objectMapper, ToolRunService runs) {
        this.sessions = sessions;
        this.selections = selections;
        this.flattener = flattener;
        this.matting = matting;
        this.holes = holes;
        this.assets = assets;
        this.objectMapper = objectMapper;
        this.runs = runs;
    }

    @Override
    public String tool() {
        return TOOL;
    }

    @Override
    public Map<String, Object> execute(ToolRun run) {
        if (run.getSessionId() == null) {
            throw new ToolException("此工具需要在编辑会话中使用");
        }
        LayerDocument document = sessions.document(run.getUserId(), run.getSessionId());
        if (SplitLayers.alreadySplit(document)) {
            return Map.of("document", json(document));
        }

        runs.report(run.getId(), 15, "读取画布", null);
        byte[] source = flattener.flatten(run.getUserId(), document);

        runs.report(run.getId(), 35, "分离主体", null);
        byte[] subject = matting.removeBackground(source);
        BufferedImage mask = MaskOps.alphaMask(subject);
        if (MaskOps.isEmpty(mask)) {
            throw new ToolException("没有识别到主体，请换一张主体更清晰的图");
        }

        runs.report(run.getId(), 55, "修复背景", null);
        byte[] background = holes.fill(run, source, mask, 55, 80);

        runs.report(run.getId(), 90, "保存图层", null);
        Asset backgroundAsset = assets.createFromBytes(
                run.getUserId(), background, AssetKind.background, AssetSource.tool);
        Asset subjectAsset = assets.createFromBytes(
                run.getUserId(), subject, AssetKind.subject, AssetSource.tool);
        LayerDocument next = SplitLayers.split(
                document, backgroundAsset.getId(), subjectAsset.getId(),
                SplitPixels.maskHash(mask));
        selections.clear(run.getUserId(), run.getSessionId());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("document", json(next));
        result.put("asset_ids", List.of(
                backgroundAsset.getId().toString(), subjectAsset.getId().toString()));
        return result;
    }

    private Map<String, Object> json(LayerDocument document) {
        return objectMapper.convertValue(document, new TypeReference<Map<String, Object>>() {
        });
    }
}
