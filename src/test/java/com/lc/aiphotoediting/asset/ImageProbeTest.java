package com.lc.aiphotoediting.asset;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageProbeTest {

    private final ImageProbe probe = new ImageProbe();

    @Test
    void readsPngWithAlpha() throws Exception {
        byte[] png = image("png", BufferedImage.TYPE_INT_ARGB, 64, 64);

        ImageMeta meta = probe.probe(png);

        assertThat(meta.imageFormat()).isEqualTo("PNG");
        assertThat(meta.contentType()).isEqualTo("image/png");
        assertThat(meta.extension()).isEqualTo("png");
        assertThat(meta.width()).isEqualTo(64);
        assertThat(meta.height()).isEqualTo(64);
        assertThat(meta.sizeBytes()).isEqualTo(png.length);
        assertThat(meta.hasAlpha()).isTrue();
    }

    @Test
    void readsJpegWithoutAlpha() throws Exception {
        byte[] jpeg = image("jpg", BufferedImage.TYPE_INT_RGB, 64, 64);

        ImageMeta meta = probe.probe(jpeg);

        assertThat(meta.imageFormat()).isEqualTo("JPEG");
        assertThat(meta.contentType()).isEqualTo("image/jpeg");
        assertThat(meta.extension()).isEqualTo("jpg");
        assertThat(meta.hasAlpha()).isFalse();
    }

    @Test
    void rejectsNonImage() {
        assertThatThrownBy(() -> probe.probe("not an image".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessage("文件已损坏或不是受支持的图片");
    }

    @Test
    void rejectsTooSmallImage() throws Exception {
        byte[] png = image("png", BufferedImage.TYPE_INT_ARGB, 16, 16);

        assertThatThrownBy(() -> probe.probe(png))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("图片过小");
    }

    private static byte[] image(String format, int type, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, type);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, format, output);
        return output.toByteArray();
    }
}
