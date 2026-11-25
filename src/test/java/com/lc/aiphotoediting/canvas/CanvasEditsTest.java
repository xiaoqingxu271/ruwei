package com.lc.aiphotoediting.canvas;

import com.lc.aiphotoediting.ratio.Ratio;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CanvasEditsTest {

    private final Layer base = layer("base-layer", 400, 300, null, null);
    private final Layer text = layer("text-layer", 200, 60, LayerKind.text, "标题");

    private final LayerDocument document = new LayerDocument(
            1000, 800, List.of(base, text));

    @Test
    void resolvesExplicitLayerByIdOrNameAndDefaultsToTopmostImage() {
        assertThat(CanvasEdits.resolveLayer(document, uuid("base-layer")).id())
                .isEqualTo(UUID.fromString(uuid("base-layer")));
        assertThat(CanvasEdits.resolveLayer(document, "标题").kind()).isEqualTo(LayerKind.text);
        assertThat(CanvasEdits.resolveLayer(document, null).name()).isEqualTo("底图");
        assertThatThrownBy(() -> CanvasEdits.resolveLayer(document, "nope"))
                .isInstanceOf(CanvasToolException.class)
                .hasMessage("图层不存在：nope");
    }

    @Test
    void movesLayerByAbsoluteOrRelativeOffset() {
        LayerDocument moved = CanvasEdits.move(document, uuid("base-layer"), 40.0, null, null, -10.0);

        Transform transform = CanvasEdits.resolveLayer(moved, uuid("base-layer")).transform();
        assertThat(transform.x()).isEqualTo(40);
        assertThat(transform.y()).isEqualTo(-10);
    }

    @Test
    void scalesByFactorOrAbsoluteKeepingFlipDirection() {
        LayerDocument flipped = CanvasEdits.flip(document, uuid("base-layer"), "horizontal");
        LayerDocument scaled = CanvasEdits.scale(flipped, uuid("base-layer"), null, 2.0, 0.5, 10.0, 20.0);

        Transform transform = CanvasEdits.resolveLayer(scaled, uuid("base-layer")).transform();
        assertThat(transform.scaleX()).isEqualTo(-2.0);
        assertThat(transform.scaleY()).isEqualTo(0.5);
        assertThat(transform.x()).isEqualTo(10);
        assertThat(transform.y()).isEqualTo(20);
    }

    @Test
    void rotatesRelativeOrAbsolute() {
        LayerDocument first = CanvasEdits.rotate(document, uuid("base-layer"), 15.0, null);
        LayerDocument second = CanvasEdits.rotate(first, uuid("base-layer"), null, 90.0);

        assertThat(CanvasEdits.resolveLayer(first, uuid("base-layer")).transform().rotation()).isEqualTo(15.0);
        assertThat(CanvasEdits.resolveLayer(second, uuid("base-layer")).transform().rotation()).isEqualTo(90.0);
    }

    @Test
    void flipsVerticallyOrHorizontally() {
        LayerDocument horizontal = CanvasEdits.flip(document, uuid("base-layer"), "horizontal");
        LayerDocument vertical = CanvasEdits.flip(document, uuid("base-layer"), "vertical");

        assertThat(CanvasEdits.resolveLayer(horizontal, uuid("base-layer")).transform().scaleX()).isEqualTo(-1.0);
        assertThat(CanvasEdits.resolveLayer(vertical, uuid("base-layer")).transform().scaleY()).isEqualTo(-1.0);
    }

    @Test
    void setsOpacityAndVisibility() {
        LayerDocument hidden = CanvasEdits.setVisible(document, uuid("base-layer"), false);
        LayerDocument faded = CanvasEdits.setOpacity(hidden, uuid("base-layer"), 0.25);

        Layer layer = CanvasEdits.resolveLayer(faded, uuid("base-layer"));
        assertThat(layer.visible()).isFalse();
        assertThat(layer.opacity()).isEqualTo(0.25);
    }

    @Test
    void editsTopmostVisibleTextAndRenamesLayer() {
        LayerDocument edited = CanvasEdits.setText(document, null, "夏日特惠", 32, "#ff0000");

        Layer layer = CanvasEdits.resolveLayer(edited, uuid("text-layer"));
        assertThat(layer.text()).isEqualTo("夏日特惠");
        assertThat(layer.name()).isEqualTo("夏日特惠");
        assertThat(layer.fontSize()).isEqualTo(32);
        assertThat(layer.fill()).isEqualTo("#ff0000");
    }

    @Test
    void reordersLayers() {
        LayerDocument top = CanvasEdits.reorder(document, uuid("base-layer"), "top");
        LayerDocument bottom = CanvasEdits.reorder(top, uuid("base-layer"), "bottom");

        assertThat(top.layers().get(top.layers().size() - 1).name()).isEqualTo("底图");
        assertThat(bottom.layers().get(0).name()).isEqualTo("底图");
    }

    @Test
    void cropsByNormalizedRectAndShiftsLayers() {
        LayerDocument cropped = CanvasEdits.crop(document, null,
                new CropRect(0.25, 0.25, 0.5, 0.5));

        assertThat(cropped.width()).isEqualTo(500);
        assertThat(cropped.height()).isEqualTo(400);
        assertThat(cropped.layers().get(0).transform().x()).isEqualTo(-250);
        assertThat(cropped.layers().get(0).transform().y()).isEqualTo(-200);
    }

    @Test
    void cropsToRatioFromCenter() {
        LayerDocument cropped = CanvasEdits.crop(document, Ratio.portrait4x5, null);

        assertThat(cropped.height()).isEqualTo(800);
        assertThat(cropped.width()).isEqualTo(640);
        assertThat(cropped.layers().get(0).transform().x()).isEqualTo(-180);
    }

    @Test
    void rejectsTinyCrop() {
        assertThatThrownBy(() -> CanvasEdits.crop(document, null,
                new CropRect(0, 0, 0.02, 0.02)))
                .isInstanceOf(CanvasToolException.class)
                .hasMessage("裁剪区域过小，最短边需不小于 32 像素");
    }

    private static Layer layer(String id, int width, int height, LayerKind kind, String name) {
        return new Layer(
                UUID.fromString(uuid(id)),
                kind == null ? LayerKind.image : kind,
                name == null ? "底图" : name,
                width,
                height,
                kind == LayerKind.image ? UUID.fromString(uuid("asset-" + id)) : null,
                Transform.identity(),
                1.0,
                true,
                false,
                null,
                null,
                null,
                null);
    }

    /** 把任意字符串稳定地映射成合法 UUID，便于测试里用可读 id。 */
    private static String uuid(String value) {
        int hash = value.hashCode();
        return new UUID(0x1234567800000000L | (hash & 0xffffffffL),
                0x0000000000000001L).toString();
    }
}
