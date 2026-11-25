package com.lc.aiphotoediting.canvas;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetSource;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentFactoryTest {

    private final Asset asset = new Asset(
            UUID.randomUUID(),
            UUID.randomUUID(),
            AssetKind.original,
            AssetSource.upload,
            "users/owner/source.png",
            "PNG",
            1080,
            1350,
            2048,
            true);

    @Test
    void buildsDocumentMatchingAssetSize() {
        LayerDocument document = DocumentFactory.of(asset);

        assertThat(document.width()).isEqualTo(1080);
        assertThat(document.height()).isEqualTo(1350);
    }

    @Test
    void createsSingleLockedBaseLayer() {
        LayerDocument document = DocumentFactory.of(asset);

        assertThat(document.layers()).hasSize(1);
        Layer layer = document.layers().get(0);
        assertThat(layer.id()).isNotNull();
        assertThat(layer.kind()).isEqualTo(LayerKind.image);
        assertThat(layer.name()).isEqualTo("底图");
        assertThat(layer.assetId()).isEqualTo(asset.getId());
        assertThat(layer.width()).isEqualTo(1080);
        assertThat(layer.height()).isEqualTo(1350);
        assertThat(layer.transform()).isEqualTo(Transform.identity());
        assertThat(layer.opacity()).isEqualTo(1.0);
        assertThat(layer.visible()).isTrue();
        assertThat(layer.locked()).isTrue();
    }
}
