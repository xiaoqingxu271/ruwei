package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.asset.AssetNotFoundException;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.queue.QueueException;
import com.lc.aiphotoediting.queue.RunQueue;
import com.lc.aiphotoediting.run.dto.GenerateIn;
import com.lc.aiphotoediting.tool.handler.GenerateImageHandler;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class GenerationService {

    private final ToolRunService runs;
    private final AssetService assets;
    private final RunQueue queue;
    private final RunQuotaService quota;

    public GenerationService(ToolRunService runs, AssetService assets, RunQueue queue,
                             RunQuotaService quota) {
        this.runs = runs;
        this.assets = assets;
        this.queue = queue;
        this.quota = quota;
    }

    public ToolRun submit(UUID userId, GenerateIn input) {
        for (UUID assetId : input.referenceAssetIds()) {
            if (assets.findForUser(assetId, userId).isEmpty()) {
                throw new AssetNotFoundException("参考图不存在");
            }
        }

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("prompt", input.prompt());
        params.put("ratio", input.ratio());
        params.put("count", input.count());
        if (input.negativePrompt() != null) {
            params.put("negative_prompt", input.negativePrompt());
        }
        if (input.seed() != null) {
            params.put("seed", input.seed());
        }
        if (!input.referenceAssetIds().isEmpty()) {
            params.put("reference_asset_ids",
                    input.referenceAssetIds().stream().map(UUID::toString).toList());
        }

        quota.check(userId);
        ToolRun run = runs.create(userId, null, GenerateImageHandler.TOOL, params);
        try {
            queue.enqueue(run.getId());
        } catch (QueueException exception) {
            // 入队失败时不要把任务永远挂在 queued
            runs.cancel(run.getId());
            throw exception;
        }
        return run;
    }

    public ToolRun get(UUID runId, UUID userId) {
        return runs.get(runId, userId);
    }
}
