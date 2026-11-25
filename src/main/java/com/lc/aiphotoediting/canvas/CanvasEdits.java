package com.lc.aiphotoediting.canvas;

import com.lc.aiphotoediting.ratio.Ratio;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 纯函数式画布编辑，会话工具与 Agent 共用。输入文档保持不变，返回新文档。
 */
public final class CanvasEdits {

    public static final int MIN_CROP = 32;

    private CanvasEdits() {
    }

    /**
     * 按 id 或名称查找图层；未指定时取最上层可见图像层。
     */
    public static Layer resolveLayer(LayerDocument document, String layerRef) {
        if (layerRef != null && !layerRef.isBlank()) {
            String wanted = layerRef.strip();
            for (Layer layer : document.layers()) {
                if (layer.id().toString().equals(wanted)) {
                    return layer;
                }
            }
            for (Layer layer : document.layers()) {
                if (wanted.equals(layer.name())) {
                    return layer;
                }
            }
            throw new CanvasToolException("图层不存在：" + wanted);
        }

        for (int index = document.layers().size() - 1; index >= 0; index--) {
            Layer layer = document.layers().get(index);
            if (layer.kind() == LayerKind.image && Boolean.TRUE.equals(layer.visible())) {
                return layer;
            }
        }
        throw new CanvasToolException("没有可操作的图层");
    }

    public static LayerDocument move(LayerDocument document, String layerRef,
                                     Double x, Double y, Double dx, Double dy) {
        if (x == null && y == null && dx == null && dy == null) {
            throw new CanvasToolException("需要坐标或位移");
        }
        Layer layer = resolveLayer(document, layerRef);
        Transform transform = layer.transform();
        double nextX = x != null ? x : transform.x() + (dx == null ? 0 : dx);
        double nextY = y != null ? y : transform.y() + (dy == null ? 0 : dy);
        return replace(document, layer, layer.withTransform(
                new Transform(nextX, nextY, transform.scaleX(), transform.scaleY(), transform.rotation())));
    }

    public static LayerDocument scale(LayerDocument document, String layerRef,
                                      Double factor, Double scaleX, Double scaleY,
                                      Double x, Double y) {
        if (factor == null && scaleX == null && scaleY == null) {
            throw new CanvasToolException("需要相对倍率或绝对缩放");
        }
        Layer layer = resolveLayer(document, layerRef);
        Transform transform = layer.transform();
        double nextX = x != null ? x : transform.x();
        double nextY = y != null ? y : transform.y();
        double nextScaleX = transform.scaleX();
        double nextScaleY = transform.scaleY();

        if (factor != null) {
            nextScaleX *= factor;
            nextScaleY *= factor;
        }
        if (scaleX != null) {
            nextScaleX = withSign(transform.scaleX(), scaleX);
        }
        if (scaleY != null) {
            nextScaleY = withSign(transform.scaleY(), scaleY);
        }

        return replace(document, layer, layer.withTransform(
                new Transform(nextX, nextY, nextScaleX, nextScaleY, transform.rotation())));
    }

    public static LayerDocument rotate(LayerDocument document, String layerRef,
                                       Double angle, Double rotation) {
        if (angle == null && rotation == null) {
            throw new CanvasToolException("需要旋转角度");
        }
        Layer layer = resolveLayer(document, layerRef);
        Transform transform = layer.transform();
        double next = angle != null ? transform.rotation() + angle : rotation;
        return replace(document, layer, layer.withTransform(
                new Transform(transform.x(), transform.y(),
                        transform.scaleX(), transform.scaleY(), next)));
    }

    public static LayerDocument flip(LayerDocument document, String layerRef, String direction) {
        Layer layer = resolveLayer(document, layerRef);
        Transform transform = layer.transform();
        double scaleX = transform.scaleX();
        double scaleY = transform.scaleY();
        if ("horizontal".equals(direction)) {
            scaleX = -scaleX;
        } else if ("vertical".equals(direction)) {
            scaleY = -scaleY;
        } else {
            throw new CanvasToolException("翻转方向需为 horizontal 或 vertical");
        }
        return replace(document, layer, layer.withTransform(
                new Transform(transform.x(), transform.y(), scaleX, scaleY, transform.rotation())));
    }

    public static LayerDocument setOpacity(LayerDocument document, String layerRef, double opacity) {
        if (opacity < 0 || opacity > 1) {
            throw new CanvasToolException("透明度需在 0–1 之间");
        }
        Layer layer = resolveLayer(document, layerRef);
        return replace(document, layer, layer.withOpacity(opacity));
    }

    public static LayerDocument setVisible(LayerDocument document, String layerRef, boolean visible) {
        Layer layer = resolveLayer(document, layerRef);
        return replace(document, layer, layer.withVisible(visible));
    }

    public static LayerDocument setText(LayerDocument document, String layerRef,
                                        String text, Integer fontSize, String fill) {
        Layer layer = resolveTextLayer(document, layerRef);
        Layer updated = layer.withText(text, fontSize == null ? layer.fontSize() : fontSize,
                fill == null ? layer.fill() : fill);
        String name = text.length() > 12 ? text.substring(0, 12) : text;
        return replace(document, layer, name.isBlank() ? updated : updated.withName(name));
    }

    public static LayerDocument reorder(LayerDocument document, String layerRef, String place) {
        Layer layer = resolveLayer(document, layerRef);
        List<Layer> layers = new ArrayList<>(document.layers());
        int index = indexOf(layers, layer.id());
        switch (place) {
            case "top" -> layers.add(layers.remove(index));
            case "bottom" -> layers.add(0, layers.remove(index));
            case "up" -> {
                if (index < layers.size() - 1) {
                    layers.set(index, layers.get(index + 1));
                    layers.set(index + 1, layer);
                }
            }
            case "down" -> {
                if (index > 0) {
                    layers.set(index, layers.get(index - 1));
                    layers.set(index - 1, layer);
                }
            }
            default -> throw new CanvasToolException("图层顺序需为 top / bottom / up / down");
        }
        return new LayerDocument(document.width(), document.height(), layers);
    }

    /**
     * 裁切画布：只平移图层，像素在渲染时按画布边界裁剪。
     */
    public static LayerDocument crop(LayerDocument document, Ratio ratio, CropRect rect) {
        if ((ratio == null) == (rect == null)) {
            throw new CanvasToolException("裁剪需要比例或裁剪框之一");
        }

        double x;
        double y;
        double width;
        double height;
        if (ratio != null) {
            int[] parts = ratio.parts();
            double[] box = fitRatio(document.width(), document.height(), parts[0], parts[1]);
            x = box[0];
            y = box[1];
            width = box[2];
            height = box[3];
        } else {
            x = rect.x() * document.width();
            y = rect.y() * document.height();
            width = rect.width() * document.width();
            height = rect.height() * document.height();
        }

        int left = Math.max(0, (int) Math.round(x));
        int top = Math.max(0, (int) Math.round(y));
        int right = Math.min(document.width(), (int) Math.round(x + width));
        int bottom = Math.min(document.height(), (int) Math.round(y + height));
        int nextWidth = Math.max(0, right - left);
        int nextHeight = Math.max(0, bottom - top);
        if (nextWidth < MIN_CROP || nextHeight < MIN_CROP) {
            throw new CanvasToolException("裁剪区域过小，最短边需不小于 " + MIN_CROP + " 像素");
        }

        List<Layer> layers = document.layers().stream()
                .map(layer -> {
                    Transform transform = layer.transform();
                    return layer.withTransform(new Transform(
                            transform.x() - left,
                            transform.y() - top,
                            transform.scaleX(),
                            transform.scaleY(),
                            transform.rotation()));
                })
                .toList();
        return new LayerDocument(nextWidth, nextHeight, layers);
    }

    private static Layer resolveTextLayer(LayerDocument document, String layerRef) {
        if (layerRef != null && !layerRef.isBlank()) {
            Layer layer = resolveLayer(document, layerRef);
            if (layer.kind() != LayerKind.text) {
                throw new CanvasToolException("只能改文字图层的文案");
            }
            return layer;
        }
        for (int index = document.layers().size() - 1; index >= 0; index--) {
            Layer layer = document.layers().get(index);
            if (layer.kind() == LayerKind.text && Boolean.TRUE.equals(layer.visible())) {
                return layer;
            }
        }
        throw new CanvasToolException("没有可编辑的文字图层");
    }

    private static LayerDocument replace(LayerDocument document, Layer target, Layer replacement) {
        List<Layer> layers = new ArrayList<>(document.layers());
        layers.set(indexOf(layers, target.id()), replacement);
        return new LayerDocument(document.width(), document.height(), layers);
    }

    private static int indexOf(List<Layer> layers, UUID id) {
        for (int index = 0; index < layers.size(); index++) {
            if (layers.get(index).id().equals(id)) {
                return index;
            }
        }
        throw new CanvasToolException("图层不存在：" + id);
    }

    private static double withSign(double current, double magnitude) {
        return Math.abs(magnitude) * (current >= 0 ? 1 : -1);
    }

    private static double[] fitRatio(int canvasWidth, int canvasHeight, int ratioWidth, int ratioHeight) {
        double width;
        double height;
        if ((long) canvasWidth * ratioHeight >= (long) canvasHeight * ratioWidth) {
            height = canvasHeight;
            width = height * ratioWidth / ratioHeight;
        } else {
            width = canvasWidth;
            height = width * ratioHeight / ratioWidth;
        }
        return new double[]{
                (canvasWidth - width) / 2,
                (canvasHeight - height) / 2,
                width,
                height
        };
    }
}
