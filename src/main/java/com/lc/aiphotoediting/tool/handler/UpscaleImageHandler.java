package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.provider.ImageProvider;
import com.lc.aiphotoediting.provider.ProviderException;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.SessionService;
import com.lc.aiphotoediting.storage.StorageService;
import com.lc.aiphotoediting.tool.ToolException;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 放大素材。当前 Provider 用本地双三次插值实现，不产生模型调用费用。
 */
@Component
public class UpscaleImageHandler implements ToolHandler {

    public static final String TOOL = "upscale_image";

    private static final int PROGRESS_BASE = 10;
    private static final int PROGRESS_RANGE = 80;

    private final ImageProvider provider;
    private final AssetService assets;
    private final StorageService storage;
    private final ToolRunService runs;
    private final SessionService sessions;
    private final SessionFlattener flattener;

    public UpscaleImageHandler(ImageProvider provider, AssetService assets,
                               StorageService storage, ToolRunService runs,
                               SessionService sessions, SessionFlattener flattener) {
        this.provider = provider;
        this.assets = assets;
        this.storage = storage;
        this.runs = runs;
        this.sessions = sessions;
        this.flattener = flattener;
    }

    @Override
    public String tool() {
        return TOOL;
    }

    @Override
    public Map<String, Object> execute(ToolRun run) {
        Map<String, Object> params = run.getParams();
        if (run.getSessionId() != null && !params.containsKey("image_asset_id")) {
            return executeSession(run);
        }
        Asset source = assets.findForUser(HandlerParams.uuid(params, "image_asset_id"), run.getUserId())
                .orElseThrow(() -> new ToolException("图片不存在"));

        byte[] enlarged = provider.upscale(
                readImage(source),
                HandlerParams.intOr(params, "scale", 2),
                (percent, stage) -> runs.report(run.getId(), scaled(percent), stage, null));

        runs.report(run.getId(), 95, "保存放大结果", null);
        Asset asset = assets.createFromBytes(
                run.getUserId(), enlarged, AssetKind.generated, AssetSource.tool);
        return Map.of("asset_ids", List.of(asset.getId().toString()));
    }

    /**
     * 会话内超分：拍平当前画布后放大；单图采用新图，已拆层只进图片墙。
     */
    private Map<String, Object> executeSession(ToolRun run) {
        LayerDocument document = sessions.document(run.getUserId(), run.getSessionId());
        int scale = Math.max(2, Math.min(4, HandlerParams.intOr(run.getParams(), "scale", 2)));

        runs.report(run.getId(), 15, "读取画布", null);
        byte[] input = flattener.flatten(run.getUserId(), document);
        runs.report(run.getId(), 30, "提升分辨率", null);

        byte[] output = provider.upscale(input, scale,
                (percent, stage) -> runs.report(run.getId(), sessionScale(percent), stage, null));
        Asset asset = assets.createFromBytes(
                run.getUserId(), output, AssetKind.generated, AssetSource.tool);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("asset_ids", List.of(asset.getId().toString()));
        if (!LayerTargets.layered(document)) {
            result.put("adopt_asset_id", asset.getId().toString());
        }
        return result;
    }

    private static int sessionScale(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        return 30 + Math.round(clamped * 55 / 100f);
    }

    private byte[] readImage(Asset asset) {
        try (InputStream input = storage.get(asset.getStorageKey())) {
            return input.readAllBytes();
        } catch (IOException exception) {
            throw new ProviderException("读取原图失败", exception);
        }
    }

    private static int scaled(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        return PROGRESS_BASE + Math.round(clamped * PROGRESS_RANGE / 100f);
    }
}
