package com.lc.aiphotoediting.canvas;

import com.lc.aiphotoediting.asset.Asset;

import java.util.List;
import java.util.UUID;

/**
 * 由素材生成初始画布：一张与素材同尺寸、锁定的底图图层。
 */
public final class DocumentFactory {

    private DocumentFactory() {
    }

    public static LayerDocument of(Asset asset) {
        Layer base = new Layer(
                UUID.randomUUID(),
                LayerKind.image,
                "底图",
                asset.getWidth(),
                asset.getHeight(),
                asset.getId(),
                Transform.identity(),
                1.0,
                true,
                true,
                null,
                null,
                null,
                null);
        return new LayerDocument(asset.getWidth(), asset.getHeight(), List.of(base));
    }
}
