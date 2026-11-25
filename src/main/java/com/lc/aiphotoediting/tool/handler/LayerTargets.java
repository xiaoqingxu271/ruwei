package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.canvas.LayerKind;
import com.lc.aiphotoediting.tool.ToolException;

import java.awt.image.BufferedImage;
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

    /**
     * 选区覆盖的最上层可见图像；没有交集时退回默认图层。
     */
    static Layer underMask(LayerDocument document, BufferedImage mask) {
        int[] box = boundingBox(mask);
        if (box == null) {
            return topImage(document);
        }
        for (int index = document.layers().size() - 1; index >= 0; index--) {
            Layer layer = document.layers().get(index);
            if (layer.kind() != LayerKind.image || layer.assetId() == null
                    || !Boolean.TRUE.equals(layer.visible())) {
                continue;
            }
            double x = layer.transform().x();
            double y = layer.transform().y();
            double width = layer.width() * Math.abs(layer.transform().scaleX());
            double height = layer.height() * Math.abs(layer.transform().scaleY());
            if (box[2] > x && box[0] < x + width
                    && box[3] > y && box[1] < y + height) {
                return layer;
            }
        }
        return topImage(document);
    }

    private static int[] boundingBox(BufferedImage mask) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < mask.getHeight(); y++) {
            for (int x = 0; x < mask.getWidth(); x++) {
                if (mask.getRaster().getSample(x, y, 0) == 0) {
                    continue;
                }
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
            }
        }
        return maxX < 0 ? null : new int[]{minX, minY, maxX + 1, maxY + 1};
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
