package com.lc.aiphotoediting.asset;

import com.lc.aiphotoediting.config.ImageWorkGuard;
import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

@Service
public class AssetService {

    // 遮罩、抠图层是会话内部产物，创作页历史素材不单独摊开
    private static final EnumSet<AssetKind> WORKING =
            EnumSet.of(AssetKind.mask, AssetKind.subject, AssetKind.background);

    private final AssetRepository assets;
    private final StorageService storage;
    private final ImageProbe probe;
    private final ImageWorkGuard guard;

    public AssetService(AssetRepository assets, StorageService storage, ImageProbe probe,
                        ImageWorkGuard guard) {
        this.assets = assets;
        this.storage = storage;
        this.probe = probe;
        this.guard = guard;
    }

    public Asset createFromBytes(UUID userId, byte[] data, AssetKind kind, AssetSource source) {
        return create(userId, data, kind, source, probe::probe);
    }

    /**
     * 处理器产出的落库入口：放大或导出的 PNG 可能超过 20 MB 上传上限，
     * 这里按产出上限校验，避免把正常结果当成非法上传拒绝。
     */
    public Asset createGenerated(UUID userId, byte[] data, AssetKind kind, AssetSource source) {
        return create(userId, data, kind, source, probe::probeGenerated);
    }

    private Asset create(UUID userId, byte[] data, AssetKind kind, AssetSource source,
                         Function<byte[], ImageMeta> inspect) {
        // 解码大图占内存最多，放进全局配额里，避免并发上传把堆打满
        ImageMeta meta = guard.run(() -> inspect.apply(data));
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

    /**
     * 一次取回多条素材，供批量详情/列表避免逐条查询。
     */
    public List<Asset> findAllForUser(Collection<UUID> ids, UUID userId) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return assets.findByIdInAndUserId(ids, userId);
    }
}
