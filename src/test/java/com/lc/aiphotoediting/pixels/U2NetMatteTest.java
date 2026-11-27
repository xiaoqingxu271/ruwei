package com.lc.aiphotoediting.pixels;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class U2NetMatteTest {

    @Test
    void bilinearResizeKeepsCorners() {
        float[] source = {0f, 10f, 20f, 30f};

        float[] target = U2NetMatte.resize(source, 2, 2, 4, 4);

        assertThat(target).hasSize(16);
        assertThat(target[0]).isEqualTo(0f);
        assertThat(target[3]).isEqualTo(10f);
        assertThat(target[12]).isEqualTo(20f);
        assertThat(target[15]).isEqualTo(30f);
    }

    @Test
    void applyAlphaMultipliesExistingTransparency() throws Exception {
        BufferedImage source = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, 0x80FFFFFF);
        source.setRGB(1, 0, 0xFFFFFFFF);
        source.setRGB(0, 1, 0xFFFFFFFF);
        source.setRGB(1, 1, 0xFFFFFFFF);

        BufferedImage output = ImageIO.read(new java.io.ByteArrayInputStream(
                U2NetMatte.applyAlpha(source, new float[]{1f, 0.5f, 0f, 1f})));

        assertThat(alpha(output, 0, 0)).isEqualTo(128);
        assertThat(alpha(output, 1, 0)).isBetween(126, 129);
        assertThat(alpha(output, 0, 1)).isZero();
        assertThat(alpha(output, 1, 1)).isEqualTo(255);
    }

    @Test
    void preprocessProducesNormalizedChw() {
        BufferedImage source = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = source.createGraphics();
        try {
            graphics.setColor(new Color(255, 0, 0));
            graphics.fillRect(0, 0, 10, 10);
        } finally {
            graphics.dispose();
        }

        float[] chw = U2NetMatte.preprocess(source);
        int plane = U2NetMatte.INPUT_SIZE * U2NetMatte.INPUT_SIZE;

        assertThat(chw).hasSize(3 * plane);
        assertThat(chw[0]).isGreaterThan(1.5f);
        assertThat(chw[plane]).isLessThan(-1.5f);
        assertThat(chw[2 * plane]).isLessThan(-1.5f);
    }

    @Test
    void runsRealModelWhenAvailable() throws Exception {
        // 本机有完整版就跑完整版，否则用随仓库的轻量版
        Path full = Path.of("models/u2net.onnx");
        Path model = Files.isRegularFile(full) ? full : Path.of("models/u2netp.onnx");
        Assumptions.assumeTrue(Files.isRegularFile(model), "未找到 U2Net 模型，跳过推理测试");

        BufferedImage source = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = source.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 200, 200);
            graphics.setColor(new Color(190, 40, 30));
            graphics.fillRoundRect(50, 40, 100, 120, 24, 24);
        } finally {
            graphics.dispose();
        }

        try (U2NetMatte matte = U2NetMatte.load(model, 1)) {
            BufferedImage output = ImageIO.read(new java.io.ByteArrayInputStream(
                    matte.removeBackground(encode(source))));

            assertThat(output.getWidth()).isEqualTo(200);
            assertThat(output.getHeight()).isEqualTo(200);
            assertThat(alpha(output, 100, 100)).isGreaterThan(200);
            assertThat(alpha(output, 2, 2)).isLessThan(60);
        }
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >>> 24;
    }

    private static byte[] encode(BufferedImage image) throws Exception {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
