package com.lc.aiphotoediting.asset;

import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class AssetService {

    // 遮罩、抠图层是会话内部产物，创作页历史素材不单独摊开
    private static final EnumSet<AssetKind> WORKING =
            EnumSet.of(AssetKind.mask, AssetKind.subject, AssetKind.background);

    private final AssetRepository assets;
    private final StorageService storage;
    private final ImageProbe probe;

    public AssetService(AssetRepository assets, StorageService storage, ImageProbe probe) {
        this.assets = assets;
        this.storage = storage;
        this.probe = probe;
    }

    public Asset createFromBytes(UUID userId, byte[] data, AssetKind kind, AssetSource source) {
        ImageMeta meta = probe.probe(data);
        UUID id = UUID.randomUUID();
        String key = "users/%s/%s.%s".formatted(userId, id, meta.extension());

        storage.put(key, new ByteArrayInputStream(data), data.length, meta.contentType());

        Asset asset = new Asset(
                id,
                userId,
                kind,
                source,
                key,
                meta.imageFormat(),
                meta.width(),
                meta.height(),
                meta.sizeBytes(),
                meta.hasAlpha());

        try {
            return assets.save(asset);
        } catch (RuntimeException exception) {
            // 数据库失败时清理已写入的对象，避免孤儿文件
            storage.delete(key);
            throw exception;
        }
    }

    public List<Asset> listForUser(UUID userId, int limit) {
        return assets.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, limit));
    }

    public List<Asset> listVisibleForUser(UUID userId, int limit) {
        return assets.findByUserIdAndKindNotInOrderByCreatedAtDesc(
                userId, WORKING, PageRequest.of(0, limit));
    }

    public Asset getForUser(UUID assetId, UUID userId) {
        return findForUser(assetId, userId).orElseThrow(AssetNotFoundException::new);
    }

    public Optional<Asset> findForUser(UUID assetId, UUID userId) {
        return assets.findByIdAndUserId(assetId, userId);
    }
}
