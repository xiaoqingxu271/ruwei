package com.lc.aiphotoediting.asset;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageProbeGeneratedTest {

    @Test
    void generatedOutputsUseTheirOwnByteBudgetInsteadOfTheUploadLimit() throws IOException {
        byte[] png = png();
        // 尾部填充的字节不影响 PNG 解码，但会让文件超过 20 MB 上传上限
        byte[] large = Arrays.copyOf(png, ImageProbe.MAX_FILE_BYTES + 1024);

        ImageProbe probe = new ImageProbe();
        assertThatThrownBy(() -> probe.probe(large))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("20 MB");

        ImageMeta meta = probe.probeGenerated(large);
        assertThat(meta.width()).isEqualTo(64);
        assertThat(meta.height()).isEqualTo(64);
        assertThat(meta.imageFormat()).isEqualTo("PNG");
    }

    private static byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
