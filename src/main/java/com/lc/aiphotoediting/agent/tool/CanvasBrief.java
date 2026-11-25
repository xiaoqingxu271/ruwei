package com.lc.aiphotoediting.agent.tool;

import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.canvas.LayerKind;
import com.lc.aiphotoediting.session.dto.SessionDetailOut;

import java.util.ArrayList;
import java.util.List;

/**
 * 给规划模型的最小画布上下文：只给决策必需的事实，不塞像素。
 */
public final class CanvasBrief {

    private CanvasBrief() {
    }

    public static String describe(SessionDetailOut session) {
        LayerDocument document = session.document();
        List<String> layers = document.layers().stream()
                .map(CanvasBrief::layerLabel)
                .toList();

        List<String> parts = new ArrayList<>();
        parts.add("画幅 %d×%d".formatted(document.width(), document.height()));
        parts.add("图层 %d 个，自下而上（%s）".formatted(
                document.layers().size(), String.join("、", layers)));
        parts.add("layer_id 填图层 id 或名字；不填则作用在最上层可见图像");
        parts.add("修订号 " + session.revision());

        session.assets().stream()
                .filter(asset -> asset.id().equals(session.currentAssetId()))
                .findFirst()
                .map(CanvasBrief::currentImage)
                .ifPresent(parts::add);

        parts.add("当前无选区");
        return String.join("；", parts);
    }

    private static String currentImage(AssetOut asset) {
        return "当前图 " + asset.imageFormat() + (asset.hasAlpha() ? "，含透明通道" : "");
    }

    private static String layerLabel(Layer layer) {
        String name = layer.name();
        if (layer.kind() == LayerKind.text && layer.text() != null && !layer.text().isBlank()) {
            String text = layer.text();
            name = "文字「" + (text.length() > 8 ? text.substring(0, 8) : text) + "」";
        }
        String label = layer.id() + "=" + name;
        return Boolean.TRUE.equals(layer.visible()) ? label : label + "·隐藏";
    }
}
