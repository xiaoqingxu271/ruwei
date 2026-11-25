package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.pixels.AdjustParams;
import com.lc.aiphotoediting.pixels.ImagePixels;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.SessionService;
import com.lc.aiphotoediting.tool.ToolException;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * 十一参调色：读取目标图层 → 像素调整 → 新素材写回该图层。
 */
@Component
public class AdjustImageHandler implements ToolHandler {

    public static final String TOOL = "adjust_image";

    private final SessionService sessions;
    private final LayerSource source;
    private final AssetService assets;
    private final ObjectMapper objectMapper;
    private final ToolRunService runs;

    public AdjustImageHandler(SessionService sessions, LayerSource source,
                              AssetService assets, ObjectMapper objectMapper,
                              ToolRunService runs) {
        this.sessions = sessions;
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
        LayerDocument document = document(run);
        Layer target = LayerTargets.resolveImage(
                document, HandlerParams.string(run.getParams(), "layer_id", null));

        runs.report(run.getId(), 20, "读取图层", null);
        byte[] input = source.read(run.getUserId(), target);
        runs.report(run.getId(), 50, "调整色彩", null);
        byte[] output = ImagePixels.adjust(
                input, AdjustParams.from(run.getParams()));
        runs.report(run.getId(), 90, "保存调色结果", null);

        return LayerWriteback.image(run, document, target, output,
                AssetKind.generated, assets, objectMapper);
    }

    private LayerDocument document(ToolRun run) {
        if (run.getSessionId() == null) {
            throw new ToolException("此工具需要在编辑会话中使用");
        }
        return sessions.document(run.getUserId(), run.getSessionId());
    }
}
