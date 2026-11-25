package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.run.ToolRun;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把像素结果写回指定图层：多层只改这一层，单图同步采用为新当前图。
 */
final class LayerWriteback {

    private LayerWriteback() {
    }

    static Map<String, Object> image(ToolRun run, LayerDocument document, Layer target,
                                     byte[] data, AssetKind kind, AssetService assets,
                                     ObjectMapper objectMapper) {
        Asset asset = assets.createFromBytes(
                run.getUserId(), data, kind, AssetSource.tool);
        LayerDocument next = LayerTargets.withAsset(document, target, asset.getId());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("document", objectMapper.convertValue(
                next, new TypeReference<Map<String, Object>>() {
                }));
        result.put("asset_ids", List.of(asset.getId().toString()));
        if (LayerTargets.singleImage(document)) {
            result.put("adopt_asset_id", asset.getId().toString());
        }
        return result;
    }
}
