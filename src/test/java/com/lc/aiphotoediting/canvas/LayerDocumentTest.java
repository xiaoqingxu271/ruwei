package com.lc.aiphotoediting.canvas;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class LayerDocumentTest {

    private final ObjectMapper objectMapper = JsonMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .build();

    @Test
    void appliesDefaultsWhenOptionalFieldsMissing() {
        LayerDocument document = objectMapper.readValue("""
                {
                  "width": 640,
                  "height": 480,
                  "layers": [{
                    "id": "6f1c2c7e-2f6a-4b7e-9f0a-0d1e2f3a4b5c",
                    "kind": "image",
                    "name": "底图",
                    "width": 640,
                    "height": 480
                  }]
                }
                """, LayerDocument.class);

        Layer layer = document.layers().get(0);
        assertThat(layer.transform()).isEqualTo(Transform.identity());
        assertThat(layer.opacity()).isEqualTo(1.0);
        assertThat(layer.visible()).isTrue();
        assertThat(layer.locked()).isFalse();
        assertThat(layer.assetId()).isNull();
    }

    @Test
    void defaultsMissingLayersToEmptyList() {
        LayerDocument document = objectMapper.readValue("""
                {"width": 1080, "height": 1080}
                """, LayerDocument.class);

        assertThat(document.layers()).isEmpty();
    }

    @Test
    void serializesFieldNamesInSnakeCase() {
        Layer layer = new Layer(
                UUID.fromString("6f1c2c7e-2f6a-4b7e-9f0a-0d1e2f3a4b5c"),
                LayerKind.text,
                "标题",
                200,
                60,
                null,
                new Transform(10, 20, 1, 1, 0),
                0.8,
                true,
                false,
                null,
                "夏日特惠",
                32,
                "#ffffff");
        LayerDocument document = new LayerDocument(1080, 1080, java.util.List.of(layer));

        String json = objectMapper.writeValueAsString(document);

        assertThat(json)
                .contains("\"layers\"")
                .contains("\"scale_x\"")
                .contains("\"font_size\"")
                .contains("\"asset_id\":null");
    }
}
