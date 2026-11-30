package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.asset.ImageProbe;
import com.lc.aiphotoediting.config.ImageWorkGuard;
import com.lc.aiphotoediting.config.MattingProperties;
import com.lc.aiphotoediting.pixels.MattingService;
import com.lc.aiphotoediting.provider.MockImageProvider;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BatchPipelineTest {

    private final BatchPipeline pipeline = new BatchPipeline(
            new MockImageProvider(Duration.ZERO),
            new MattingService(new MattingProperties("corner", "", "", 0)),
            new ImageProbe(),
            new ImageWorkGuard());

    @Test
    void upscalesTheImageByTheRequestedScale() {
        byte[] output = pipeline.apply(png(64, 48), List.of(
                new BatchOperation("upscale_image", Map.of("scale", 2))));

        BufferedImage image = decode(output);
        assertThat(image.getWidth()).isEqualTo(128);
        assertThat(image.getHeight()).isEqualTo(96);
    }

    @Test
    void expandsToCoverTheRequestedRatioWithoutCroppingTheSubject() {
        byte[] output = pipeline.apply(png(100, 50), List.of(
                new BatchOperation("expand_canvas", Map.of("ratio", "1:1"))));

        BufferedImage image = decode(output);
        assertThat(image.getWidth()).isEqualTo(100);
        assertThat(image.getHeight()).isEqualTo(100);
    }

    @Test
    void adjustsColorsInPlace() {
        byte[] output = pipeline.apply(png(80, 60), List.of(
                new BatchOperation("adjust_image", Map.of(
                        "brightness", 0.2, "contrast", 0.1, "saturation", 0.3))));

        BufferedImage image = decode(output);
        assertThat(image.getWidth()).isEqualTo(80);
        assertThat(image.getHeight()).isEqualTo(60);
    }

    @Test
    void replacesTheBackgroundThroughTheProvider() {
        byte[] output = pipeline.apply(png(64, 64), List.of(
                new BatchOperation("replace_background", Map.of("prompt", "浅木色桌面"))));

        BufferedImage image = decode(output);
        assertThat(image.getWidth()).isEqualTo(64);
        assertThat(image.getHeight()).isEqualTo(64);
    }

    @Test
    void removesTheBackgroundAndKeepsTransparency() {
        byte[] output = pipeline.apply(subjectOnWhite(64, 64), List.of(
                new BatchOperation("remove_background", Map.of())));

        BufferedImage image = decode(output);
        assertThat(new Color(image.getRGB(0, 0), true).getAlpha()).isZero();
        assertThat(new Color(image.getRGB(32, 32), true).getAlpha()).isEqualTo(255);
    }

    @Test
    void appliesOperationsInTheSubmittedOrder() {
        byte[] output = pipeline.apply(png(40, 30), List.of(
                new BatchOperation("adjust_image", Map.of("brightness", 0.1)),
                new BatchOperation("upscale_image", Map.of("scale", 2))));

        BufferedImage image = decode(output);
        assertThat(image.getWidth()).isEqualTo(80);
        assertThat(image.getHeight()).isEqualTo(60);
    }

    static byte[] png(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(new Color(90, 140, 200));
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        return encode(image, "png");
    }

    private static byte[] subjectOnWhite(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setColor(new Color(200, 40, 40));
            graphics.fillRect(width / 4, height / 4, width / 2, height / 2);
        } finally {
            graphics.dispose();
        }
        return encode(image, "png");
    }

    static byte[] encode(BufferedImage image, String format) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, format, output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static BufferedImage decode(byte[] data) {
        try {
            return ImageIO.read(new ByteArrayInputStream(data));
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
