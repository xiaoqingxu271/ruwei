package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.canvas.LayerKind;
import com.lc.aiphotoediting.canvas.SplitLayers;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 把当前选区提升为独立图层：抠出物体、原位置补背景。
 * 未拆层时画布变成「背景 + 物体」；已拆层时背景合成、其他图像层挖空。
 */
@Component
public class PromoteObjectHandler implements ToolHandler {

    public static final String TOOL = "promote_object_to_layer";

    private final SessionService sessions;
    private final SelectionService selections;
    private final SessionFlattener flattener;
    private final HoleFiller holes;
    private final LayerSource source;
    private final AssetService assets;
    private final ObjectMapper objectMapper;
    private final ToolRunService runs;

    public PromoteObjectHandler(SessionService sessions, SelectionService selections,
                                SessionFlattener flattener, HoleFiller holes,
                                LayerSource source, AssetService assets,
                                ObjectMapper objectMapper, ToolRunService runs) {
        this.sessions = sessions;
        this.selections = selections;
        this.flattener = flattener;
        this.holes = holes;
        this.source = source;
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
        byte[] maskPng = selections.maskForTool(run, document);
        if (maskPng == null) {
            throw new ToolException("请先点选或涂抹要拆出的物体");
        }
        BufferedImage mask = MaskOps.fromOverlay(maskPng);
        String hash = SplitPixels.maskHash(mask);
        if (alreadyPromoted(document, hash)) {
            selections.clear(run.getUserId(), run.getSessionId());
            return Map.of("document", json(document));
        }

        runs.report(run.getId(), 20, "读取选区", null);
        byte[] flat = flattener.flatten(run.getUserId(), document, false);
        Optional<SplitPixels.Cut> cut = SplitPixels.cut(flat, mask);
        if (cut.isEmpty()) {
            throw new ToolException("选区为空，请重新选择");
        }

        runs.report(run.getId(), 45, "修复原位置", null);
        byte[] filled = holes.fill(run, flat, mask, 45, 80);

        Asset objectAsset = assets.createFromBytes(
                run.getUserId(), cut.get().png(), AssetKind.subject, AssetSource.tool);
        String name = HandlerParams.string(run.getParams(), "name", null);
        if (name == null || name.isBlank()) {
            name = "物体" + (objectCount(document) + 1);
        }
        Layer object = SplitLayers.object(objectAsset.getId(), name.strip(),
                cut.get().x(), cut.get().y(), cut.get().width(), cut.get().height(), hash);

        List<String> assetIds = new ArrayList<>();
        assetIds.add(objectAsset.getId().toString());
        LayerDocument next;
        if (SplitLayers.alreadySplit(document)) {
            Map<UUID, UUID> replacements = new HashMap<>();
            for (Layer layer : document.layers()) {
                if (layer.kind() != LayerKind.image || layer.assetId() == null) {
                    continue;
                }
                byte[] patched = patch(run, layer, mask, filled);
                if (patched == null) {
                    continue;
                }
                AssetKind kind = SplitLayers.BACKGROUND_ID.equals(layer.id())
                        ? AssetKind.background
                        : AssetKind.subject;
                Asset asset = assets.createFromBytes(
                        run.getUserId(), patched, kind, AssetSource.tool);
                replacements.put(layer.assetId(), asset.getId());
                assetIds.add(asset.getId().toString());
            }
            next = SplitLayers.promoteOntoSplit(document, object, replacements);
        } else {
            Asset background = assets.createFromBytes(
                    run.getUserId(), filled, AssetKind.background, AssetSource.tool);
            next = SplitLayers.promoteUnsplitted(document, background.getId(), object);
            assetIds.add(0, background.getId().toString());
        }

        selections.clear(run.getUserId(), run.getSessionId());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("document", json(next));
        result.put("asset_ids", assetIds);
        return result;
    }

    private byte[] patch(ToolRun run, Layer layer, BufferedImage mask, byte[] filled) {
        byte[] data;
        try {
            data = source.read(run.getUserId(), layer);
        } catch (ToolException exception) {
            return null;
        }
        if (SplitLayers.BACKGROUND_ID.equals(layer.id())) {
            return MaskOps.png(MaskOps.applyMasked(data, filled, mask, 1));
        }
        return SplitPixels.punch(data, mask, layer.transform().x(), layer.transform().y());
    }

    private static boolean alreadyPromoted(LayerDocument document, String hash) {
        return document.layers().stream()
                .anyMatch(layer -> hash.equals(layer.sourceHash()));
    }

    private static long objectCount(LayerDocument document) {
        return document.layers().stream()
                .filter(layer -> layer.sourceHash() != null
                        && !SplitLayers.SUBJECT_ID.equals(layer.id()))
                .count();
    }

    private Map<String, Object> json(LayerDocument document) {
        return objectMapper.convertValue(document, new TypeReference<Map<String, Object>>() {
        });
    }
}
