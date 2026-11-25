package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.provider.EditRequest;
import com.lc.aiphotoediting.provider.ImageProvider;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.SessionService;
import com.lc.aiphotoediting.tool.ToolException;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 换背景：单图写回背景层并采用；多图或已拆层拍平成整图只进图片墙。
 */
@Component
public class ReplaceBackgroundHandler implements ToolHandler {

    public static final String TOOL = "replace_background";

    private final SessionService sessions;
    private final SessionFlattener flattener;
    private final LayerSource source;
    private final ImageProvider provider;
    private final AssetService assets;
    private final ObjectMapper objectMapper;
    private final ToolRunService runs;

    public ReplaceBackgroundHandler(SessionService sessions, SessionFlattener flattener,
                                    LayerSource source, ImageProvider provider,
                                    AssetService assets, ObjectMapper objectMapper,
                                    ToolRunService runs) {
        this.sessions = sessions;
        this.flattener = flattener;
        this.source = source;
        this.provider = provider;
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
        Map<String, Object> params = run.getParams();
        LayerDocument document = sessions.document(run.getUserId(), run.getSessionId());
        Layer target = LayerTargets.background(document);
        boolean layered = LayerTargets.layered(document);
        int count = Math.max(1, Math.min(4, HandlerParams.intOr(params, "count", 1)));

        runs.report(run.getId(), 15, "读取背景", null);
        String prompt = HandlerParams.required(params, "prompt");
        byte[] input = layered || !LayerTargets.BACKGROUND_NAME.equals(target.name())
                ? flattener.flatten(run.getUserId(), document)
                : source.read(run.getUserId(), target);

        runs.report(run.getId(), 30, "生成新背景", null);
        List<byte[]> images = provider.edit(new EditRequest(
                        "只替换背景，保持主体、光线和边缘不变。新背景：" + prompt,
                        input, count, null, null,
                        HandlerParams.string(params, "negative_prompt", null)),
                (percent, stage) -> runs.report(run.getId(), scaled(percent), stage, null));
        if (images.isEmpty()) {
            throw new ToolException("模型没有返回图片");
        }

        if (count > 1 || layered) {
            runs.report(run.getId(), 95, "候选已加入图片墙，点选采用", null);
            return stored(run, images);
        }

        AssetKind kind = LayerTargets.BACKGROUND_NAME.equals(target.name())
                ? AssetKind.background
                : AssetKind.generated;
        return LayerWriteback.image(run, document, target, images.get(0),
                kind, assets, objectMapper);
    }

    private Map<String, Object> stored(ToolRun run, List<byte[]> images) {
        List<String> assetIds = new ArrayList<>(images.size());
        for (byte[] data : images) {
            Asset asset = assets.createFromBytes(
                    run.getUserId(), data, AssetKind.generated, AssetSource.tool);
            assetIds.add(asset.getId().toString());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("asset_ids", assetIds);
        return result;
    }

    private static int scaled(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        return 30 + Math.round(clamped * 55 / 100f);
    }
}
