package com.lc.aiphotoediting.asset.dto;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.storage.StorageService;

import java.time.Instant;
import java.util.UUID;

public record AssetOut(
        UUID id,
        AssetKind kind,
        AssetSource source,
        String imageFormat,
        int width,
        int height,
        int sizeBytes,
        boolean hasAlpha,
        Instant createdAt,
        String url
) {

    public static AssetOut from(Asset asset, StorageService storage) {
        return new AssetOut(
                asset.getId(),
                asset.getKind(),
                asset.getSource(),
                asset.getImageFormat(),
                asset.getWidth(),
                asset.getHeight(),
                asset.getSizeBytes(),
                asset.isHasAlpha(),
                asset.getCreatedAt(),
                storage.signedUrl(asset.getStorageKey()));
    }
}
