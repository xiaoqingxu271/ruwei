package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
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
 * 去背景：从图像边缘连通生长抠除背景，结果作为 subject 素材写回目标图层。
 */
@Component
public class RemoveBackgroundHandler implements ToolHandler {

    public static final String TOOL = "remove_background";

    private final SessionService sessions;
    private final LayerSource source;
    private final AssetService assets;
    private final ObjectMapper objectMapper;
    private final ToolRunService runs;

    public RemoveBackgroundHandler(SessionService sessions, LayerSource source,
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
        if (run.getSessionId() == null) {
            throw new ToolException("此工具需要在编辑会话中使用");
        }
        LayerDocument document = sessions.document(run.getUserId(), run.getSessionId());
        Layer target = LayerTargets.resolveImage(
                document, HandlerParams.string(run.getParams(), "layer_id", null));

        runs.report(run.getId(), 20, "识别主体", null);
        byte[] input = source.read(run.getUserId(), target);
        runs.report(run.getId(), 55, "去除背景", null);
        byte[] output = ImagePixels.removeBackground(input);
        runs.report(run.getId(), 90, "保存抠图结果", null);

        return LayerWriteback.image(run, document, target, output,
                AssetKind.subject, assets, objectMapper);
    }
}
