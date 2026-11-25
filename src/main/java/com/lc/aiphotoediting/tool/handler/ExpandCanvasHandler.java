package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.provider.EditRequest;
import com.lc.aiphotoediting.provider.ImageProvider;
import com.lc.aiphotoediting.ratio.Ratio;
import com.lc.aiphotoediting.ratio.Ratios;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.SessionService;
import com.lc.aiphotoediting.tool.ToolException;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 扩图：按目标比例算刚好包住原图的画幅，拍平后交给模型补全。
 * 单图直接采用为当前图；已拆层只进图片墙。
 */
@Component
public class ExpandCanvasHandler implements ToolHandler {

    public static final String TOOL = "expand_canvas";

    private static final String DEFAULT_PROMPT = "自然延伸画面边缘，保持主体完整";

    private final SessionService sessions;
    private final SessionFlattener flattener;
    private final ImageProvider provider;
    private final AssetService assets;
    private final ToolRunService runs;

    public ExpandCanvasHandler(SessionService sessions, SessionFlattener flattener,
                               ImageProvider provider, AssetService assets,
                               ToolRunService runs) {
        this.sessions = sessions;
        this.flattener = flattener;
        this.provider = provider;
        this.assets = assets;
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
        Ratio ratio = ratioOf(HandlerParams.required(run.getParams(), "ratio"));
        int[] size = Ratios.coverSize(document.width(), document.height(), ratio);

        runs.report(run.getId(), 15, "读取画布", null);
        byte[] input = flattener.flatten(run.getUserId(), document);

        runs.report(run.getId(), 30, "延伸画幅", null);
        List<byte[]> images = provider.edit(new EditRequest(
                        HandlerParams.string(run.getParams(), "prompt", DEFAULT_PROMPT),
                        input, 1, size[0], size[1], null),
                (percent, stage) -> runs.report(run.getId(), scaled(percent), stage, null));
        if (images.isEmpty()) {
            throw new ToolException("模型没有返回图片");
        }

        List<String> assetIds = new ArrayList<>(images.size());
        for (byte[] data : images) {
            Asset asset = assets.createFromBytes(
                    run.getUserId(), data, AssetKind.generated, AssetSource.tool);
            assetIds.add(asset.getId().toString());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("asset_ids", assetIds);
        if (!LayerTargets.layered(document)) {
            result.put("adopt_asset_id", assetIds.get(0));
        }
        return result;
    }

    private static Ratio ratioOf(String value) {
        try {
            return Ratio.fromValue(value);
        } catch (IllegalArgumentException exception) {
            throw new ToolException(exception.getMessage());
        }
    }

    private static int scaled(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        return 30 + Math.round(clamped * 55 / 100f);
    }
}
