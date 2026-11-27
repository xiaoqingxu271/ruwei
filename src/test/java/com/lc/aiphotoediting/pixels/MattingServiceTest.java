package com.lc.aiphotoediting.pixels;

import com.lc.aiphotoediting.config.MattingProperties;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class MattingServiceTest {

    @Test
    void cornerProviderFallsBackToLocalMatting() throws Exception {
        byte[] source = encode(sample());
        MattingService service = new MattingService(
                new MattingProperties("corner", "models/u2netp.onnx", "", 0));

        assertThat(service.removeBackground(source))
                .isEqualTo(ImagePixels.removeBackground(source));
    }

    @Test
    void missingModelFallsBackWithoutFailing() throws Exception {
        byte[] source = encode(sample());
        MattingService service = new MattingService(
                new MattingProperties("auto", "models/not-found.onnx", "", 0));

        byte[] output = service.removeBackground(source);

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(output));
        assertThat(image.getWidth()).isEqualTo(40);
        assertThat(image.getRGB(1, 1) >>> 24).isZero();
        assertThat(image.getRGB(20, 20) >>> 24).isEqualTo(255);
    }

    private static BufferedImage sample() {
        BufferedImage image = new BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 40, 40);
            graphics.setColor(new Color(190, 40, 30));
            graphics.fillRect(12, 12, 16, 16);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static byte[] encode(BufferedImage image) throws Exception {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
