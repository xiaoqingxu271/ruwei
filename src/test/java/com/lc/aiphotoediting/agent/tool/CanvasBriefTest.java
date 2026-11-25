package com.lc.aiphotoediting.agent.tool;

import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.canvas.LayerKind;
import com.lc.aiphotoediting.canvas.Transform;
import com.lc.aiphotoediting.session.dto.SessionDetailOut;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CanvasBriefTest {

    @Test
    void describesCanvasLayersAndCurrentAsset() {
        UUID assetId = UUID.randomUUID();
        UUID baseId = UUID.randomUUID();
        UUID textId = UUID.randomUUID();
        Layer base = new Layer(baseId, LayerKind.image, "底图", 640, 480, assetId,
                Transform.identity(), 1.0, true, true, null, null, null, null);
        Layer text = new Layer(textId, LayerKind.text, "标题", 320, 80, null,
                Transform.identity(), 1.0, false, false, null, "夏季新品", 48, "#141414");
        LayerDocument document = new LayerDocument(640, 480, List.of(base, text));
        AssetOut current = new AssetOut(assetId, AssetKind.original, AssetSource.upload,
                "PNG", 640, 480, 1024, true, Instant.now(), "http://example.test/a.png");
        SessionDetailOut session = new SessionDetailOut(UUID.randomUUID(), "会话", 3, 1,
                assetId, assetId, Instant.now(), Instant.now(), document, null,
                List.of(current), false, false);

        String brief = CanvasBrief.describe(session);

        assertThat(brief)
                .contains("画幅 640×480")
                .contains("图层 2 个")
                .contains(baseId + "=底图")
                .contains(textId + "=文字「夏季新品」")
                .contains("·隐藏")
                .contains("修订号 3")
                .contains("当前图 PNG，含透明通道")
                .contains("无选区");
    }
}
