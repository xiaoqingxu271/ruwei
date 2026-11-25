package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.run.dto.RunOut;
import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 把任务结果里的素材 ID 展开成带签名 URL 的响应，生成、编辑、放大共用。
 */
@Service
public class RunOutputService {

    private final AssetService assets;
    private final StorageService storage;

    public RunOutputService(AssetService assets, StorageService storage) {
        this.assets = assets;
        this.storage = storage;
    }

    /**
     * 签名 URL 有有效期，每次读取任务时重新签发。
     */
    public List<AssetOut> candidates(ToolRun run) {
        Object raw = run.getResult().get("asset_ids");
        if (!(raw instanceof List<?> ids)) {
            return List.of();
        }

        List<AssetOut> candidates = new ArrayList<>(ids.size());
        for (Object item : ids) {
            UUID assetId;
            try {
                assetId = UUID.fromString(item.toString());
            } catch (IllegalArgumentException exception) {
                continue;
            }
            Optional<Asset> asset = assets.findForUser(assetId, run.getUserId());
            asset.ifPresent(value -> candidates.add(AssetOut.from(value, storage)));
        }
        return candidates;
    }

    public RunOut output(ToolRun run) {
        return RunOut.of(run, candidates(run));
    }
}
