package com.lc.aiphotoediting.selection;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import javax.imageio.ImageIO;

import static org.assertj.core.api.Assertions.assertThat;

class MaskOpsTest {

    @Test
    void pointClickOnUniformObjectSelectsWholeObject() throws Exception {
        BufferedImage source = canvas(64, 48, Color.WHITE);
        fill(source, 20, 12, 24, 24, new Color(200, 40, 40));

        BufferedImage mask = MaskOps.selectPoints(png(source),
                List.of(new Point2D.Double(0.5, 0.5)));

        assertThat(gray(mask, 21, 13)).isEqualTo(255);
        assertThat(gray(mask, 43, 35)).isEqualTo(255);
        assertThat(gray(mask, 5, 5)).isZero();
        assertThat(gray(mask, 32, 45)).isZero();
    }

    @Test
    void pointClickOnTinyDetailFallsBackToCircle() throws Exception {
        BufferedImage source = canvas(64, 48, Color.WHITE);
        fill(source, 32, 24, 1, 1, new Color(0, 160, 0));

        BufferedImage mask = MaskOps.selectPoints(png(source),
                List.of(new Point2D.Double(32.0 / 64, 24.0 / 48)));

        assertThat(gray(mask, 32, 24)).isEqualTo(255);
        assertThat(gray(mask, 42, 24)).isEqualTo(255);
        assertThat(gray(mask, 0, 0)).isZero();
    }

    @Test
    void strokesFillClosedPolygonAndKeepOutline() {
        BufferedImage mask = MaskOps.selectStrokes(100, 80, List.of(List.of(
                new Point2D.Double(0.2, 0.2),
                new Point2D.Double(0.8, 0.2),
                new Point2D.Double(0.8, 0.8),
                new Point2D.Double(0.2, 0.8))), 0.03, null);

        assertThat(gray(mask, 50, 40)).isEqualTo(255);
        assertThat(gray(mask, 25, 25)).isEqualTo(255);
        assertThat(gray(mask, 2, 2)).isZero();
    }

    @Test
    void strokesUnionWithExistingMask() {
        BufferedImage base = grayMask(20, 20);
        base.getRaster().setSample(2, 2, 0, 255);

        BufferedImage mask = MaskOps.selectStrokes(20, 20,
                List.of(List.of(new Point2D.Double(0.9, 0.9))), 0.03, base);

        assertThat(gray(mask, 2, 2)).isEqualTo(255);
        assertThat(gray(mask, 18, 18)).isGreaterThan(0);
    }

    @Test
    void overlayUsesSelectionColorAndRoundTripsAlpha() throws Exception {
        BufferedImage mask = grayMask(10, 10);
        mask.getRaster().setSample(3, 3, 0, 255);

        byte[] overlay = MaskOps.overlayPng(mask);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(overlay));

        assertThat(decoded.getRGB(3, 3)).isEqualTo(0xFF5F98AD);
        assertThat(decoded.getRGB(0, 0) >>> 24).isZero();

        BufferedImage restored = MaskOps.fromOverlay(overlay);
        assertThat(gray(restored, 3, 3)).isEqualTo(255);
        assertThat(gray(restored, 0, 0)).isZero();
    }

    @Test
    void layerMaskOffsetsCanvasMaskAndDetectsEmptyIntersection() {
        BufferedImage canvasMask = grayMask(100, 80);
        canvasMask.getRaster().setSample(60, 40, 0, 255);

        BufferedImage local = MaskOps.forLayer(canvasMask, 50, 30, 50, 40);
        assertThat(gray(local, 10, 10)).isEqualTo(255);
        assertThat(gray(local, 0, 0)).isZero();

        BufferedImage empty = MaskOps.forLayer(canvasMask, 80, 60, 20, 20);
        assertThat(MaskOps.isEmpty(empty)).isTrue();
    }

    @Test
    void applyMaskedKeepsOutsidePixelsAndReplacesInside() throws Exception {
        BufferedImage source = canvas(10, 10, new Color(200, 40, 40));
        BufferedImage edited = canvas(10, 10, new Color(20, 60, 200));
        BufferedImage mask = grayMask(10, 10);
        fillGray(mask, 4, 4, 2, 2);

        BufferedImage result = MaskOps.applyMasked(
                png(source), png(edited), mask, 0);

        assertThat(result.getRGB(0, 0)).isEqualTo(0xFFC82828);
        assertThat(result.getRGB(4, 4)).isEqualTo(0xFF143CC8);
        assertThat(result.getRGB(4, 4) >>> 24).isEqualTo(255);
    }

    @Test
    void dilateExpandsMaskByRadius() {
        BufferedImage mask = grayMask(20, 20);
        mask.getRaster().setSample(10, 10, 0, 255);

        BufferedImage grown = MaskOps.dilate(mask, 2);

        assertThat(gray(grown, 10, 10)).isEqualTo(255);
        assertThat(gray(grown, 12, 10)).isEqualTo(255);
        assertThat(gray(grown, 15, 10)).isZero();
    }

    @Test
    void alphaMaskSelectsOnlyOpaquePixels() throws Exception {
        BufferedImage source = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = source.createGraphics();
        try {
            graphics.setColor(new Color(200, 40, 40, 255));
            graphics.fillRect(5, 0, 5, 10);
        } finally {
            graphics.dispose();
        }

        BufferedImage mask = MaskOps.alphaMask(png(source));

        assertThat(gray(mask, 2, 2)).isZero();
        assertThat(gray(mask, 7, 2)).isEqualTo(255);
    }

    private static BufferedImage canvas(int width, int height, Color color) {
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

    private static void fill(BufferedImage image, int x, int y, int width, int height, Color color) {
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(x, y, width, height);
        } finally {
            graphics.dispose();
        }
    }

    private static BufferedImage grayMask(int width, int height) {
        return new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
    }

    private static void fillGray(BufferedImage mask, int x, int y, int width, int height) {
        for (int yy = y; yy < y + height; yy++) {
            for (int xx = x; xx < x + width; xx++) {
                mask.getRaster().setSample(xx, yy, 0, 255);
            }
        }
    }

    private static int gray(BufferedImage mask, int x, int y) {
        return mask.getRaster().getSample(x, y, 0);
    }

    static byte[] png(BufferedImage image) throws Exception {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
