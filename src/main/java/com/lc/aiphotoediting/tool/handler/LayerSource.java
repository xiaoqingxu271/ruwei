package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.storage.StorageService;
import com.lc.aiphotoediting.tool.ToolException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/**
 * 读取图层对应的素材字节。
 */
@Component
public class LayerSource {

    private final AssetService assets;
    private final StorageService storage;

    public LayerSource(AssetService assets, StorageService storage) {
        this.assets = assets;
        this.storage = storage;
    }

    public byte[] read(UUID userId, Layer layer) {
        if (layer.assetId() == null) {
            throw new ToolException("该图层没有可处理的图像");
        }
        Asset asset = assets.findForUser(layer.assetId(), userId)
                .orElseThrow(() -> new ToolException("图层素材不存在"));
        try (InputStream input = storage.get(asset.getStorageKey())) {
            return input.readAllBytes();
        } catch (IOException exception) {
            throw new ToolException("读取图层图像失败", exception);
        }
    }
}
