package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.canvas.LayerKind;
import com.lc.aiphotoediting.tool.ToolException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 图层定位与替换。像素工具默认作用于最上层可见图像层。
 */
final class LayerTargets {

    static final String BACKGROUND_NAME = "背景";

    private LayerTargets() {
    }

    static Layer resolveImage(LayerDocument document, String reference) {
        if (reference == null || reference.isBlank()) {
            return topImage(document);
        }
        for (Layer layer : document.layers()) {
            if (layer.id().toString().equals(reference) || layer.name().equals(reference)) {
                return requireImage(layer);
            }
        }
        throw new ToolException("图层不存在：" + reference);
    }

    static Layer background(LayerDocument document) {
        for (Layer layer : document.layers()) {
            if (BACKGROUND_NAME.equals(layer.name()) && layer.kind() == LayerKind.image) {
                return layer;
            }
        }
        return topImage(document);
    }

    static Layer topImage(LayerDocument document) {
        Layer fallback = null;
        for (int index = document.layers().size() - 1; index >= 0; index--) {
            Layer layer = document.layers().get(index);
            if (layer.kind() != LayerKind.image || layer.assetId() == null) {
                continue;
            }
            if (Boolean.TRUE.equals(layer.visible())) {
                return layer;
            }
            if (fallback == null) {
                fallback = layer;
            }
        }
        if (fallback == null) {
            throw new ToolException("没有可处理的图像图层");
        }
        return fallback;
    }

    static Layer requireImage(Layer layer) {
        if (layer.kind() != LayerKind.image || layer.assetId() == null) {
            throw new ToolException("该图层没有可处理的图像");
        }
        return layer;
    }

    static boolean singleImage(LayerDocument document) {
        return imageCount(document) <= 1;
    }

    static boolean layered(LayerDocument document) {
        return imageCount(document) > 1;
    }

    static LayerDocument withAsset(LayerDocument document, Layer target, UUID assetId) {
        List<Layer> layers = new ArrayList<>(document.layers().size());
        for (Layer layer : document.layers()) {
            layers.add(layer.id().equals(target.id()) ? layer.withAsset(assetId) : layer);
        }
        return new LayerDocument(document.width(), document.height(), layers);
    }

    private static int imageCount(LayerDocument document) {
        int count = 0;
        for (Layer layer : document.layers()) {
            if (layer.kind() == LayerKind.image && layer.assetId() != null) {
                count++;
            }
        }
        return count;
    }
}
