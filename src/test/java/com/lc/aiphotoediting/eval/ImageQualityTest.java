package com.lc.aiphotoediting.eval;

import com.lc.aiphotoediting.pixels.SplitPixels;
import com.lc.aiphotoediting.selection.MaskOps;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 评测用像素指标自身的回归：alpha IoU、MAE、PSNR、contain。
 */
class ImageQualityTest {

    @Test
    void cutMatchesMaskAlphaExactly() throws Exception {
        BufferedImage source = canvas(100, 100, Color.WHITE);
        Graphics2D graphics = source.createGraphics();
        graphics.setColor(new Color(200, 40, 40));
        graphics.fillRect(30, 30, 40, 40);
        graphics.dispose();
        BufferedImage mask = mask(100, 100, 30, 30, 40, 40);

        SplitPixels.Cut cut = SplitPixels.cut(MaskOps.png(source), mask).orElseThrow();
        BufferedImage cutImage = ImageIO.read(new ByteArrayInputStream(cut.png()));

        assertThat(cut.x()).isEqualTo(30);
        assertThat(cut.y()).isEqualTo(30);
        assertThat(ImageQuality.alphaIou(cutImage, alphaCrop(mask, cut))).isEqualTo(1.0);
    }

    @Test
    void identicalImagesScorePerfectly() {
        BufferedImage image = canvas(40, 30, new Color(10, 20, 30));

        assertThat(ImageQuality.mae(image, copy(image))).isZero();
        assertThat(ImageQuality.psnr(image, copy(image))).isInfinite();
    }

    @Test
    void containsFindsExactSubImage() {
        BufferedImage canvas = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        BufferedImage patch = canvas(40, 40, new Color(200, 40, 40));
        Graphics2D graphics = canvas.createGraphics();
        graphics.drawImage(patch, 30, 30, null);
        graphics.dispose();

        assertThat(ImageQuality.contains(canvas, patch)).isTrue();
        assertThat(ImageQuality.contains(canvas, canvas(40, 40, Color.BLUE))).isFalse();
    }

    private static BufferedImage canvas(int width, int height, Color color) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        return image;
    }

    private static BufferedImage copy(BufferedImage source) {
        BufferedImage image = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.drawImage(source, 0, 0, null);
        graphics.dispose();
        return image;
    }

    private static BufferedImage mask(int width, int height, int x, int y, int w, int h) {
        BufferedImage mask = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D graphics = mask.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(x, y, w, h);
        graphics.dispose();
        return mask;
    }

    private static BufferedImage alphaCrop(BufferedImage mask, SplitPixels.Cut cut) {
        BufferedImage crop = new BufferedImage(cut.width(), cut.height(),
                BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < cut.height(); y++) {
            for (int x = 0; x < cut.width(); x++) {
                if (mask.getRaster().getSample(cut.x() + x, cut.y() + y, 0) > 0) {
                    crop.setRGB(x, y, 0xFF000000);
                }
            }
        }
        return crop;
    }
}
