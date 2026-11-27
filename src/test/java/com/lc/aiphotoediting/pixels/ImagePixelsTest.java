package com.lc.aiphotoediting.pixels;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ImagePixelsTest {

    @Test
    void brightnessLiftsEveryChannel() throws Exception {
        BufferedImage source = image(4, 4, (x, y) -> argb(255, 100, 100, 100));

        BufferedImage output = decode(ImagePixels.adjust(encode(source),
                AdjustParams.from(Map.of("brightness", 0.5))));

        assertThat(red(output, 0, 0)).isGreaterThan(100);
        assertThat(green(output, 0, 0)).isGreaterThan(100);
        assertThat(blue(output, 0, 0)).isGreaterThan(100);
        assertThat(alpha(output, 0, 0)).isEqualTo(255);
    }

    @Test
    void contrastSpreadsTonesAroundTheMean() throws Exception {
        BufferedImage source = image(4, 4,
                (x, y) -> x < 2 ? argb(255, 100, 100, 100) : argb(255, 200, 200, 200));

        BufferedImage output = decode(ImagePixels.adjust(encode(source),
                AdjustParams.from(Map.of("contrast", 0.5))));

        assertThat(red(output, 0, 0)).isLessThan(100);
        assertThat(red(output, 3, 0)).isGreaterThan(200);
    }

    @Test
    void saturationMinusOneTurnsGray() throws Exception {
        BufferedImage source = image(2, 2, (x, y) -> argb(255, 200, 40, 80));

        BufferedImage output = decode(ImagePixels.adjust(encode(source),
                AdjustParams.from(Map.of("saturation", -1))));

        int pixel = output.getRGB(0, 0);
        assertThat((pixel >> 16) & 0xFF).isEqualTo((pixel >> 8) & 0xFF);
        assertThat((pixel >> 8) & 0xFF).isEqualTo(pixel & 0xFF);
    }

    @Test
    void temperatureWarmsRedAndCoolsBlue() throws Exception {
        BufferedImage source = image(2, 2, (x, y) -> argb(255, 120, 120, 120));

        BufferedImage output = decode(ImagePixels.adjust(encode(source),
                AdjustParams.from(Map.of("temperature", 1))));

        assertThat(red(output, 0, 0)).isGreaterThan(120);
        assertThat(blue(output, 0, 0)).isLessThan(120);
    }

    @Test
    void shadowsLiftDarkPixelsMoreThanBrightOnes() throws Exception {
        BufferedImage source = image(2, 1,
                (x, y) -> x == 0 ? argb(255, 40, 40, 40) : argb(255, 220, 220, 220));

        BufferedImage output = decode(ImagePixels.adjust(encode(source),
                AdjustParams.from(Map.of("shadows", 1))));

        int darkGain = red(output, 0, 0) - 40;
        int brightGain = red(output, 1, 0) - 220;
        assertThat(darkGain).isGreaterThan(brightGain);
    }

    @Test
    void highlightsLiftBrightPixelsMoreThanDarkOnes() throws Exception {
        BufferedImage source = image(2, 1,
                (x, y) -> x == 0 ? argb(255, 40, 40, 40) : argb(255, 220, 220, 220));

        BufferedImage output = decode(ImagePixels.adjust(encode(source),
                AdjustParams.from(Map.of("highlights", 1))));

        int darkGain = red(output, 0, 0) - 40;
        int brightGain = red(output, 1, 0) - 220;
        assertThat(brightGain).isGreaterThan(darkGain);
    }

    @Test
    void vignetteDarkensCornersMoreThanCenter() throws Exception {
        BufferedImage source = image(9, 9, (x, y) -> argb(255, 200, 200, 200));

        BufferedImage output = decode(ImagePixels.adjust(encode(source),
                AdjustParams.from(Map.of("vignette", 1))));

        assertThat(red(output, 0, 0)).isLessThan(red(output, 4, 4));
    }

    @Test
    void keepsAlphaChannel() throws Exception {
        BufferedImage source = image(2, 2, (x, y) -> argb(128, 80, 120, 200));

        BufferedImage output = decode(ImagePixels.adjust(encode(source),
                AdjustParams.from(Map.of("brightness", 0.2))));

        assertThat(alpha(output, 0, 0)).isEqualTo(128);
    }

    @Test
    void sharpnessAndClarityRunWithoutChangingDimensions() throws Exception {
        BufferedImage source = image(6, 6,
                (x, y) -> (x + y) % 2 == 0 ? argb(255, 60, 60, 60) : argb(255, 200, 200, 200));

        BufferedImage output = decode(ImagePixels.adjust(encode(source),
                AdjustParams.from(Map.of("sharpness", 0.8, "clarity", 0.6))));

        assertThat(output.getWidth()).isEqualTo(6);
        assertThat(output.getHeight()).isEqualTo(6);
    }

    @Test
    void removesFourCornerBackgroundAndKeepsSubject() throws Exception {
        BufferedImage source = image(10, 10, (x, y) ->
                x >= 3 && x <= 6 && y >= 3 && y <= 6
                        ? argb(255, 200, 30, 30)
                        : argb(255, 255, 255, 255));

        BufferedImage output = decode(ImagePixels.removeBackground(encode(source)));

        assertThat(alpha(output, 0, 0)).isZero();
        assertThat(alpha(output, 4, 4)).isEqualTo(255);
        assertThat(red(output, 4, 4)).isEqualTo(200);
        assertThat(green(output, 4, 4)).isEqualTo(30);
    }

    @Test
    void removesGradientBackgroundButKeepsSubject() throws Exception {
        BufferedImage source = image(80, 60, (x, y) -> {
            if (x >= 30 && x <= 50 && y >= 20 && y <= 40) {
                return argb(255, 190, 40, 30);
            }
            int level = 40 + x * 2;
            return argb(255, level, level + 15, level + 40);
        });

        BufferedImage output = decode(ImagePixels.removeBackground(encode(source)));

        assertThat(alpha(output, 0, 30)).isZero();
        assertThat(alpha(output, 79, 30)).isZero();
        assertThat(alpha(output, 20, 10)).isZero();
        assertThat(alpha(output, 40, 30)).isEqualTo(255);
        assertThat(red(output, 40, 30)).isEqualTo(190);
    }

    @Test
    void removesBackgroundWithSeveralFlatColors() throws Exception {
        BufferedImage source = image(80, 80, (x, y) -> {
            if (x >= 30 && x <= 50 && y >= 30 && y <= 50) {
                return argb(255, 200, 30, 30);
            }
            return y < 40 ? argb(255, 90, 140, 210) : argb(255, 140, 100, 60);
        });

        BufferedImage output = decode(ImagePixels.removeBackground(encode(source)));

        assertThat(alpha(output, 5, 5)).isZero();
        assertThat(alpha(output, 5, 75)).isZero();
        assertThat(alpha(output, 40, 40)).isEqualTo(255);
    }

    @Test
    void fallsBackWhenSoftEdgesLetTheFloodEatTheSubject() throws Exception {
        // 暗背景上有一小块亮斑（贴边），白色主体经 16px 柔边过渡：
        // 连通生长会顺着柔边把主体吃光，保守兜底应把主体救回来。
        BufferedImage source = image(100, 100, (x, y) -> {
            if (y < 5 && x >= 40 && x <= 60) {
                return argb(255, 245, 240, 235);
            }
            double distance = Math.hypot(x - 50, y - 50);
            if (distance <= 25) {
                return argb(255, 250, 250, 245);
            }
            if (distance <= 41) {
                double blend = (41 - distance) / 16;
                return argb(255,
                        (int) Math.round(80 + 170 * blend),
                        (int) Math.round(70 + 180 * blend),
                        (int) Math.round(60 + 185 * blend));
            }
            return argb(255, 80, 70, 60);
        });

        BufferedImage output = decode(ImagePixels.removeBackground(encode(source)));

        assertThat(alpha(output, 0, 50)).isZero();
        assertThat(alpha(output, 50, 50)).isEqualTo(255);
    }

    private static BufferedImage image(int width, int height, Pixel painter) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, painter.color(x, y));
            }
        }
        return image;
    }

    private static byte[] encode(BufferedImage image) throws Exception {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }

    private static BufferedImage decode(byte[] data) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(data));
    }

    private static int argb(int alpha, int red, int green, int blue) {
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return (image.getRGB(x, y) >>> 24) & 0xFF;
    }

    private static int red(BufferedImage image, int x, int y) {
        return (image.getRGB(x, y) >> 16) & 0xFF;
    }

    private static int green(BufferedImage image, int x, int y) {
        return (image.getRGB(x, y) >> 8) & 0xFF;
    }

    private static int blue(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) & 0xFF;
    }

    @FunctionalInterface
    private interface Pixel {
        int color(int x, int y);
    }
}
