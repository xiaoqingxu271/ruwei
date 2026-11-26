package com.lc.aiphotoediting.canvas;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 拆层与提升图层的文档构造。背景层与主体层使用固定 id，
 * 既便于判断「已拆层」，也不依赖用户可能修改的图层名。
 */
public final class SplitLayers {

    public static final UUID BACKGROUND_ID =
            UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    public static final UUID SUBJECT_ID =
            UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    public static final String BACKGROUND_NAME = "背景";
    public static final String SUBJECT_NAME = "主体";

    private SplitLayers() {
    }

    public static boolean alreadySplit(LayerDocument document) {
        return document.layers().stream()
                .anyMatch(layer -> BACKGROUND_ID.equals(layer.id()));
    }

    public static Layer background(UUID assetId, int width, int height) {
        return new Layer(BACKGROUND_ID, LayerKind.image, BACKGROUND_NAME, width, height,
                assetId, Transform.identity(), 1.0, true, true, null, null, null, null);
    }

    public static Layer subject(UUID assetId, int width, int height, String hash) {
        return new Layer(SUBJECT_ID, LayerKind.image, SUBJECT_NAME, width, height,
                assetId, Transform.identity(), 1.0, true, false, hash, null, null, null);
    }

    public static Layer object(UUID assetId, String name, int x, int y,
                              int width, int height, String hash) {
        return new Layer(objectId(hash), LayerKind.image, name, width, height,
                assetId, new Transform(x, y, 1, 1, 0), 1.0, true, false, hash,
                null, null, null);
    }

    public static UUID objectId(String hash) {
        return UUID.nameUUIDFromBytes(("object-" + hash).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 拆层结果：背景在下、主体在上，原有文字/形状层保留在最上。
     */
    public static LayerDocument split(LayerDocument document, UUID backgroundAssetId,
                                      UUID subjectAssetId, String hash) {
        List<Layer> layers = new ArrayList<>();
        layers.add(background(backgroundAssetId, document.width(), document.height()));
        layers.add(subject(subjectAssetId, document.width(), document.height(), hash));
        layers.addAll(overlays(document));
        return new LayerDocument(document.width(), document.height(), layers);
    }

    /**
     * 未拆层时提升物体：原画布变成背景层，物体独立成层，文字保留。
     */
    public static LayerDocument promoteUnsplitted(LayerDocument document,
                                                  UUID backgroundAssetId, Layer object) {
        List<Layer> layers = new ArrayList<>();
        layers.add(background(backgroundAssetId, document.width(), document.height()));
        layers.add(object);
        layers.addAll(overlays(document));
        return new LayerDocument(document.width(), document.height(), layers);
    }

    /**
     * 已拆层时提升物体：背景/其他图像层替换为打过补丁的素材，
     * 物体层插在文字/形状层下面，保持文字在最上。
     */
    public static LayerDocument promoteOntoSplit(LayerDocument document, Layer object,
                                                 Map<UUID, UUID> replacements) {
        List<Layer> layers = new ArrayList<>(document.layers().size() + 1);
        boolean inserted = false;
        for (Layer layer : document.layers()) {
            if (!inserted && layer.kind() != LayerKind.image) {
                layers.add(object);
                inserted = true;
            }
            UUID replacement = layer.assetId() == null ? null : replacements.get(layer.assetId());
            layers.add(replacement == null ? layer : layer.withAsset(replacement));
        }
        if (!inserted) {
            layers.add(object);
        }
        return new LayerDocument(document.width(), document.height(), layers);
    }

    /**
     * 文字与形状层不参与拆层，原样保留在最上。
     */
    private static List<Layer> overlays(LayerDocument document) {
        return document.layers().stream()
                .filter(layer -> layer.kind() != LayerKind.image || layer.assetId() == null)
                .toList();
    }
}
