package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.provider.GenerateRequest;
import com.lc.aiphotoediting.provider.ImageProvider;
import com.lc.aiphotoediting.provider.ProviderException;
import com.lc.aiphotoediting.ratio.Ratio;
import com.lc.aiphotoediting.ratio.Ratios;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.storage.StorageService;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 文生图：调用模型生成候选图，再把字节转存为素材。
 * 模型返回的链接会过期，必须落到自有存储后再对外暴露。
 */
@Component
public class GenerateImageHandler implements ToolHandler {

    public static final String TOOL = "generate_image";

    // 模型进度只占 10–85，给保存素材留出余量
    private static final int PROGRESS_BASE = 10;
    private static final int PROGRESS_RANGE = 75;

    private final ImageProvider provider;
    private final AssetService assets;
    private final StorageService storage;
    private final ToolRunService runs;

    public GenerateImageHandler(ImageProvider provider, AssetService assets,
                                StorageService storage, ToolRunService runs) {
        this.provider = provider;
        this.assets = assets;
        this.storage = storage;
        this.runs = runs;
    }

    @Override
    public String tool() {
        return TOOL;
    }

    @Override
    public Map<String, Object> execute(ToolRun run) {
        Map<String, Object> params = run.getParams();
        Ratio ratio = Ratio.fromValue(HandlerParams.string(params, "ratio", "1:1"));
        int[] size = Ratios.sizeOf(ratio);

        GenerateRequest request = new GenerateRequest(
                HandlerParams.required(params, "prompt"),
                size[0],
                size[1],
                HandlerParams.intOr(params, "count", 4),
                (String) params.get("negative_prompt"),
                HandlerParams.longOr(params, "seed"),
                referenceImages(run));

        List<byte[]> images = provider.generate(request, (percent, stage) ->
                runs.report(run.getId(), scaled(percent), stage, null));

        runs.report(run.getId(), 90, "保存候选图", null);

        List<String> assetIds = new ArrayList<>(images.size());
        for (byte[] data : images) {
            Asset asset = assets.createFromBytes(
                    run.getUserId(), data, AssetKind.generated, AssetSource.generate);
            assetIds.add(asset.getId().toString());
        }
        return Map.of("asset_ids", assetIds);
    }

    private List<byte[]> referenceImages(ToolRun run) {
        Object raw = run.getParams().get("reference_asset_ids");
        if (!(raw instanceof List<?> ids) || ids.isEmpty()) {
            return List.of();
        }

        List<byte[]> images = new ArrayList<>(ids.size());
        for (Object item : ids) {
            UUID assetId = UUID.fromString(item.toString());
            Asset asset = assets.findForUser(assetId, run.getUserId())
                    .orElseThrow(() -> new ProviderException("参考图不存在"));
            try (InputStream input = storage.get(asset.getStorageKey())) {
                images.add(input.readAllBytes());
            } catch (IOException exception) {
                throw new ProviderException("读取参考图失败", exception);
            }
        }
        return images;
    }

    private static int scaled(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        return PROGRESS_BASE + Math.round(clamped * PROGRESS_RANGE / 100f);
    }

}
