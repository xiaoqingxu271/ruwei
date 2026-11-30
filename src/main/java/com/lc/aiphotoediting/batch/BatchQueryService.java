package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.batch.dto.BatchItemOut;
import com.lc.aiphotoediting.batch.dto.BatchOut;
import com.lc.aiphotoediting.run.RunNotFoundException;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.run.dto.RunOut;
import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 批量任务的读模型：任务主体来自 tool_runs，逐项状态与产物来自 batch_items，
 * 素材一次批量取回，避免列表页 N+1 查询。
 */
@Service
public class BatchQueryService {

    private final ToolRunService runs;
    private final BatchItemService items;
    private final AssetService assets;
    private final StorageService storage;

    public BatchQueryService(ToolRunService runs, BatchItemService items,
                             AssetService assets, StorageService storage) {
        this.runs = runs;
        this.items = items;
        this.assets = assets;
        this.storage = storage;
    }

    @Transactional(readOnly = true)
    public BatchOut detail(UUID userId, UUID runId) {
        ToolRun run = runs.get(runId, userId);
        if (!BatchTools.TOOL.equals(run.getTool())) {
            throw new RunNotFoundException();
        }
        return toOut(run);
    }

    @Transactional(readOnly = true)
    public List<BatchOut> list(UUID userId, int limit) {
        return runs.recentForUserByTool(userId, BatchTools.TOOL, limit).stream()
                .map(this::toOut)
                .toList();
    }

    private BatchOut toOut(ToolRun run) {
        List<BatchItem> batchItems = items.itemsOf(run.getId());

        Set<UUID> assetIds = new LinkedHashSet<>();
        for (BatchItem item : batchItems) {
            assetIds.add(item.getAssetId());
            for (UUID outputId : outputIds(item)) {
                assetIds.add(outputId);
            }
        }
        Map<UUID, Asset> byId = assets.findAllForUser(assetIds, run.getUserId()).stream()
                .collect(Collectors.toMap(Asset::getId, Function.identity()));

        List<BatchItemOut> result = new ArrayList<>(batchItems.size());
        for (BatchItem item : batchItems) {
            Asset source = byId.get(item.getAssetId());
            if (source == null) {
                continue;
            }
            List<AssetOut> outputs = outputIds(item).stream()
                    .map(byId::get)
                    .filter(java.util.Objects::nonNull)
                    .map(asset -> AssetOut.from(asset, storage))
                    .toList();
            result.add(new BatchItemOut(
                    AssetOut.from(source, storage),
                    item.getStatus().name(),
                    item.getError(),
                    outputs));
        }
        return new BatchOut(RunOut.of(run, List.of()), result, run.getCreatedAt());
    }

    private static List<UUID> outputIds(BatchItem item) {
        List<UUID> ids = new ArrayList<>(item.getOutputs().size());
        for (Map<String, Object> output : item.getOutputs()) {
            Object raw = output.get("asset_id");
            if (raw == null) {
                continue;
            }
            try {
                ids.add(UUID.fromString(raw.toString()));
            } catch (IllegalArgumentException ignored) {
                // 历史或手工数据里的非法 id 直接跳过，不影响整批展示
            }
        }
        return ids;
    }
}
