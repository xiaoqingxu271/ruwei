package com.lc.aiphotoediting.canvas;

import java.util.UUID;

/**
 * 画布图层。只存元数据，像素通过 {@code assetId} 指向 assets 表。
 * 反序列化时缺省字段由紧凑构造器兜底：旧文档或前端省略字段时不应得到 opacity=0、visible=false。
 */
public record Layer(
        UUID id,
        LayerKind kind,
        String name,
        int width,
        int height,
        UUID assetId,
        Transform transform,
        Double opacity,
        Boolean visible,
        Boolean locked,
        String sourceHash,
        String text,
        Integer fontSize,
        String fill
) {

    public Layer {
        transform = transform == null ? Transform.identity() : transform;
        opacity = opacity == null ? 1.0 : Math.max(0, Math.min(1, opacity));
        visible = visible == null || visible;
        locked = locked != null && locked;
    }

    public Layer withAsset(UUID value) {
        return new Layer(id, kind, name, width, height, value, transform,
                opacity, visible, locked, sourceHash, text, fontSize, fill);
    }

    public Layer withTransform(Transform value) {
        return new Layer(id, kind, name, width, height, assetId, value,
                opacity, visible, locked, sourceHash, text, fontSize, fill);
    }

    public Layer withOpacity(Double value) {
        return new Layer(id, kind, name, width, height, assetId, transform,
                value, visible, locked, sourceHash, text, fontSize, fill);
    }

    public Layer withVisible(Boolean value) {
        return new Layer(id, kind, name, width, height, assetId, transform,
                opacity, value, locked, sourceHash, text, fontSize, fill);
    }

    public Layer withText(String value, Integer size, String color) {
        return new Layer(id, kind, name, width, height, assetId, transform,
                opacity, visible, locked, sourceHash, value, size, color);
    }

    public Layer withName(String value) {
        return new Layer(id, kind, value, width, height, assetId, transform,
                opacity, visible, locked, sourceHash, text, fontSize, fill);
    }
}
