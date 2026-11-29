package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.asset.AssetNotFoundException;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.queue.QueueException;
import com.lc.aiphotoediting.queue.RunQueue;
import com.lc.aiphotoediting.run.dto.EditIn;
import com.lc.aiphotoediting.run.dto.UpscaleIn;
import com.lc.aiphotoediting.tool.handler.EditImageHandler;
import com.lc.aiphotoediting.tool.handler.UpscaleImageHandler;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 图生图与放大的任务提交，鉴权后把参数写进 {@code tool_runs} 并入队。
 */
@Service
public class EditService {

    private final ToolRunService runs;
    private final AssetService assets;
    private final RunQueue queue;
    private final RunQuotaService quota;

    public EditService(ToolRunService runs, AssetService assets, RunQueue queue,
                       RunQuotaService quota) {
        this.runs = runs;
        this.assets = assets;
        this.queue = queue;
        this.quota = quota;
    }

    public ToolRun submitEdit(UUID userId, EditIn input) {
        requireAsset(input.imageAssetId(), userId);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("image_asset_id", input.imageAssetId().toString());
        params.put("prompt", input.prompt());
        params.put("count", input.count());
        if (input.ratio() != null) {
            params.put("ratio", input.ratio());
        }
        if (input.negativePrompt() != null) {
            params.put("negative_prompt", input.negativePrompt());
        }
        return enqueue(userId, EditImageHandler.TOOL, params);
    }

    public ToolRun submitUpscale(UUID userId, UpscaleIn input) {
        requireAsset(input.assetId(), userId);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("image_asset_id", input.assetId().toString());
        params.put("scale", input.scale());
        return enqueue(userId, UpscaleImageHandler.TOOL, params);
    }

    private ToolRun enqueue(UUID userId, String tool, Map<String, Object> params) {
        quota.check(userId);
        ToolRun run = runs.create(userId, null, tool, params);
        try {
            queue.enqueue(run.getId());
        } catch (QueueException exception) {
            runs.cancel(run.getId());
            throw exception;
        }
        return run;
    }

    private void requireAsset(UUID assetId, UUID userId) {
        if (assets.findForUser(assetId, userId).isEmpty()) {
            throw new AssetNotFoundException("图片不存在");
        }
    }
}
