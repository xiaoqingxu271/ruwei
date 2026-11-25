package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.provider.EditRequest;
import com.lc.aiphotoediting.provider.ImageProvider;
import com.lc.aiphotoediting.provider.ProviderException;
import com.lc.aiphotoediting.ratio.Ratio;
import com.lc.aiphotoediting.ratio.Ratios;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.storage.StorageService;
import com.lc.aiphotoediting.tool.ToolException;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 图生图：按提示词改已有素材。指定 ratio 时换成交付画幅，否则保持原图比例并缩放到编辑尺寸。
 */
@Component
public class EditImageHandler implements ToolHandler {

    public static final String TOOL = "edit_image";

    private static final int PROGRESS_BASE = 10;
    private static final int PROGRESS_RANGE = 75;

    private final ImageProvider provider;
    private final AssetService assets;
    private final StorageService storage;
    private final ToolRunService runs;

    public EditImageHandler(ImageProvider provider, AssetService assets,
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
        Asset source = assets.findForUser(HandlerParams.uuid(params, "image_asset_id"), run.getUserId())
                .orElseThrow(() -> new ToolException("原图不存在"));
        byte[] image = readImage(source);

        int[] size = targetSize(source, HandlerParams.string(params, "ratio", null));
        EditRequest request = new EditRequest(
                HandlerParams.required(params, "prompt"),
                image,
                HandlerParams.intOr(params, "count", 1),
                size[0],
                size[1],
                (String) params.get("negative_prompt"));

        List<byte[]> images = provider.edit(request, (percent, stage) ->
                runs.report(run.getId(), scaled(percent), stage, null));

        runs.report(run.getId(), 90, "保存编辑结果", null);

        List<String> assetIds = new ArrayList<>(images.size());
        for (byte[] data : images) {
            Asset asset = assets.createFromBytes(
                    run.getUserId(), data, AssetKind.generated, AssetSource.tool);
            assetIds.add(asset.getId().toString());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("asset_ids", assetIds);
        result.put("source_asset_id", source.getId().toString());
        return result;
    }

    private static int[] targetSize(Asset source, String ratio) {
        if (ratio != null && !ratio.isBlank()) {
            return Ratios.sizeOf(Ratio.fromValue(ratio));
        }
        return Ratios.fitEditSize(source.getWidth(), source.getHeight());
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
