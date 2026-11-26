package com.lc.aiphotoediting.canvas;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SplitLayersTest {

    private static final UUID BASE_ASSET = UUID.randomUUID();
    private static final UUID BACKGROUND_ASSET = UUID.randomUUID();
    private static final UUID SUBJECT_ASSET = UUID.randomUUID();

    @Test
    void splitBuildsBackgroundAndSubjectUnderText() {
        Layer base = image(UUID.randomUUID(), "底图", BASE_ASSET, true);
        Layer text = new Layer(UUID.randomUUID(), LayerKind.text, "标题", 100, 30, null,
                new Transform(10, 10, 1, 1, 0), 1.0, true, false, null,
                "新品上市", 24, "#141414");
        LayerDocument document = new LayerDocument(400, 300, List.of(base, text));

        LayerDocument split = SplitLayers.split(document, BACKGROUND_ASSET, SUBJECT_ASSET, "abc123");

        assertThat(split.width()).isEqualTo(400);
        assertThat(split.layers()).extracting(Layer::name).containsExactly("背景", "主体", "标题");
        Layer background = split.layers().get(0);
        assertThat(background.id()).isEqualTo(SplitLayers.BACKGROUND_ID);
        assertThat(background.assetId()).isEqualTo(BACKGROUND_ASSET);
        assertThat(background.locked()).isTrue();
        assertThat(background.width()).isEqualTo(400);
        Layer subject = split.layers().get(1);
        assertThat(subject.id()).isEqualTo(SplitLayers.SUBJECT_ID);
        assertThat(subject.sourceHash()).isEqualTo("abc123");
        assertThat(subject.locked()).isFalse();
        assertThat(split.layers().get(2)).isEqualTo(text);
    }

    @Test
    void alreadySplitDetectsBackgroundLayer() {
        LayerDocument base = new LayerDocument(100, 100, List.of(
                image(UUID.randomUUID(), "底图", BASE_ASSET, true)));
        assertThat(SplitLayers.alreadySplit(base)).isFalse();

        LayerDocument split = SplitLayers.split(base, BACKGROUND_ASSET, SUBJECT_ASSET, "hash");
        assertThat(SplitLayers.alreadySplit(split)).isTrue();

        LayerDocument promoted = SplitLayers.promoteUnsplitted(
                base, BACKGROUND_ASSET, object("hash", 5, 6));
        assertThat(SplitLayers.alreadySplit(promoted)).isTrue();
    }

    @Test
    void objectIdIsStablePerHash() {
        Layer first = object("same", 10, 20);
        Layer second = object("same", 10, 20);

        assertThat(first.id()).isEqualTo(second.id());
        assertThat(first.id()).isNotEqualTo(object("other", 10, 20).id());
        assertThat(first.sourceHash()).isEqualTo("same");
        assertThat(first.transform().x()).isEqualTo(10);
        assertThat(first.transform().y()).isEqualTo(20);
        assertThat(first.width()).isEqualTo(30);
        assertThat(first.height()).isEqualTo(40);
    }

    @Test
    void promoteReplacesAssetsAndAppendsObject() {
        LayerDocument split = SplitLayers.split(
                new LayerDocument(100, 100, List.of(image(UUID.randomUUID(), "底图", BASE_ASSET, true))),
                BACKGROUND_ASSET, SUBJECT_ASSET, "hash");
        UUID patched = UUID.randomUUID();

        LayerDocument promoted = SplitLayers.promoteOntoSplit(split, object("object", 5, 5),
                Map.of(SUBJECT_ASSET, patched));

        assertThat(promoted.layers()).hasSize(3);
        assertThat(promoted.layers().get(1).assetId()).isEqualTo(patched);
        assertThat(promoted.layers().get(2).sourceHash()).isEqualTo("object");
        assertThat(promoted.layers().get(2).name()).isEqualTo("物体1");
    }

    private static Layer object(String hash, int x, int y) {
        return SplitLayers.object(UUID.randomUUID(), "物体1", x, y, 30, 40, hash);
    }

    private static Layer image(UUID id, String name, UUID asset, boolean locked) {
        return new Layer(id, LayerKind.image, name, 400, 300, asset,
                Transform.identity(), 1.0, true, locked, null, null, null, null);
    }
}
