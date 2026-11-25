package com.lc.aiphotoediting.canvas;

import java.util.List;

/**
 * 画布文档，整份以 JSON 存在 edit_sessions.document 中。
 * 图层顺序即绘制顺序，数组末尾在最上层。
 */
public record LayerDocument(int width, int height, List<Layer> layers) {

    public LayerDocument {
        layers = layers == null ? List.of() : List.copyOf(layers);
    }
}
