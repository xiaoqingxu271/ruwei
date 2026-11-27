package com.lc.aiphotoediting.pixels;

import com.lc.aiphotoediting.selection.MaskOps;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class SplitPixelsTest {

    @Test
    void cutsObjectToBoundingBox() {
        BufferedImage source = canvas(100, 100, Color.WHITE);
        fill(source, 20, 30, 30, 40, new Color(200, 40, 40));
        BufferedImage mask = rectMask(100, 100, 20, 30, 30, 40);
        mask.getRaster().setSample(25, 35, 0, 0);

        SplitPixels.Cut cut = SplitPixels.cut(png(source), mask).orElseThrow();

        assertThat(cut.x()).isEqualTo(20);
        assertThat(cut.y()).isEqualTo(30);
        assertThat(cut.width()).isEqualTo(30);
        assertThat(cut.height()).isEqualTo(40);

        BufferedImage cropped = MaskOps.decode(cut.png());
        assertThat(cropped.getWidth()).isEqualTo(30);
        assertThat(cropped.getHeight()).isEqualTo(40);
        assertThat(alpha(cropped, 15, 20)).isEqualTo(255);
        assertThat(alpha(cropped, 5, 5)).isEqualTo(0);
        assertThat(colorAt(cropped, 15, 20)).isEqualTo(new Color(200, 40, 40).getRGB() & 0xFFFFFF);
    }

    @Test
    void returnsEmptyForBlankMask() {
        BufferedImage source = canvas(32, 32, Color.WHITE);

        Optional<SplitPixels.Cut> cut = SplitPixels.cut(png(source), MaskOps.empty(32, 32));

        assertThat(cut).isEmpty();
    }

    @Test
    void punchesCanvasMaskAreaTransparent() {
        BufferedImage source = canvas(40, 40, new Color(30, 120, 200));

        byte[] punched = SplitPixels.punch(png(source), rectMask(40, 40, 5, 5, 10, 10), 0, 0);
        BufferedImage image = MaskOps.decode(punched);

        assertThat(alpha(image, 10, 10)).isEqualTo(0);
        assertThat(alpha(image, 2, 2)).isEqualTo(255);
        assertThat(colorAt(image, 2, 2)).isEqualTo(new Color(30, 120, 200).getRGB() & 0xFFFFFF);
    }

    @Test
    void punchHonoursLayerOrigin() {
        BufferedImage source = canvas(20, 20, new Color(30, 120, 200));

        byte[] punched = SplitPixels.punch(png(source), rectMask(50, 50, 25, 25, 5, 5), 25, 25);
        BufferedImage image = MaskOps.decode(punched);

        assertThat(alpha(image, 2, 2)).isEqualTo(0);
        assertThat(alpha(image, 15, 15)).isEqualTo(255);
    }

    @Test
    void expandsMaskAroundEdges() {
        BufferedImage mask = MaskOps.empty(100, 100);
        mask.getRaster().setSample(50, 50, 0, 255);

        BufferedImage grown = SplitPixels.expand(mask);

        assertThat(sample(grown, 50, 50)).isEqualTo(255);
        assertThat(sample(grown, 56, 50)).isGreaterThan(0);
        assertThat(sample(grown, 90, 90)).isEqualTo(0);
    }

    @Test
    void fillsHoleWithoutChangingOutside() {
        BufferedImage source = canvas(80, 80, new Color(220, 220, 220));
        fill(source, 25, 25, 30, 30, new Color(210, 40, 40));

        byte[] filled = SplitPixels.fillBackground(png(source), rectMask(80, 80, 25, 25, 30, 30));
        BufferedImage image = MaskOps.decode(filled);

        assertThat(colorAt(image, 2, 2)).isEqualTo(new Color(220, 220, 220).getRGB() & 0xFFFFFF);
        assertThat(colorAt(image, 40, 40)).isNotEqualTo(new Color(210, 40, 40).getRGB() & 0xFFFFFF);
        assertThat(Math.abs(red(image, 40, 40) - 220)).isLessThan(8);
        assertThat(Math.abs(green(image, 40, 40) - 220)).isLessThan(8);
    }

    @Test
    void fillsHoleWithNearestBackgroundColors() {
        BufferedImage source = canvas(240, 160, Color.WHITE);
        fill(source, 0, 0, 120, 160, new Color(220, 220, 220));
        fill(source, 120, 0, 120, 160, new Color(40, 40, 40));

        byte[] filled = SplitPixels.fillBackground(png(source), rectMask(240, 160, 80, 40, 80, 80));
        BufferedImage image = MaskOps.decode(filled);

        // 洞左半边应接近左侧浅背景，右半边接近右侧深背景，而不是整洞一个平均色
        assertThat(red(image, 90, 80)).isGreaterThan(red(image, 150, 80) + 40);
    }

    @Test
    void maskHashIsStableAndShort() {
        BufferedImage first = rectMask(30, 30, 5, 5, 10, 10);
        BufferedImage second = rectMask(30, 30, 5, 5, 10, 10);
        BufferedImage different = rectMask(30, 30, 15, 15, 5, 5);

        assertThat(SplitPixels.maskHash(first)).hasSize(16);
        assertThat(SplitPixels.maskHash(first)).isEqualTo(SplitPixels.maskHash(second));
        assertThat(SplitPixels.maskHash(first)).isNotEqualTo(SplitPixels.maskHash(different));
    }

    static BufferedImage canvas(int width, int height, Color color) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    static void fill(BufferedImage image, int x, int y, int width, int height, Color color) {
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(x, y, width, height);
        } finally {
            graphics.dispose();
        }
    }

    static BufferedImage rectMask(int width, int height, int x, int y, int w, int h) {
        BufferedImage mask = MaskOps.empty(width, height);
        for (int row = y; row < y + h; row++) {
            for (int column = x; column < x + w; column++) {
                mask.getRaster().setSample(column, row, 0, 255);
            }
        }
        return mask;
    }

    static byte[] png(BufferedImage image) {
        return MaskOps.png(image);
    }

    static int alpha(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >>> 24;
    }

    static int colorAt(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) & 0x00FFFFFF;
    }

    static int red(BufferedImage image, int x, int y) {
        return (image.getRGB(x, y) >> 16) & 0xFF;
    }

    static int green(BufferedImage image, int x, int y) {
        return (image.getRGB(x, y) >> 8) & 0xFF;
    }

    static int sample(BufferedImage mask, int x, int y) {
        return mask.getRaster().getSample(x, y, 0);
    }
}
