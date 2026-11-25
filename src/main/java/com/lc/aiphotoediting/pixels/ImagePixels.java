package com.lc.aiphotoediting.pixels;

import com.lc.aiphotoediting.tool.ToolException;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 纯 Java 像素工具：十一参调色与四角抠图。只处理 8 位 sRGB，输出 PNG 并保留 alpha。
 */
public final class ImagePixels {

    private static final double CORNER_TOLERANCE = 28;

    private ImagePixels() {
    }

    public static byte[] adjust(byte[] data, AdjustParams params) {
        BufferedImage image = toArgb(data);
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);

        if (params.brightness() != 0) {
            applyBrightness(pixels, params.brightness());
        }
        if (params.contrast() != 0) {
            applyContrast(pixels, params.contrast());
        }
        if (params.saturation() != 0) {
            applySaturation(pixels, params.saturation());
        }
        if (params.sharpness() != 0) {
            applySharpness(pixels, width, height, params.sharpness());
        }
        if (params.highlights() != 0 || params.shadows() != 0) {
            applyTone(pixels, params.highlights(), params.shadows());
        }
        if (params.temperature() != 0 || params.tint() != 0) {
            applyWhiteBalance(pixels, params.temperature(), params.tint());
        }
        if (params.vibrance() != 0) {
            applyVibrance(pixels, params.vibrance());
        }
        if (params.clarity() != 0) {
            applyClarity(pixels, width, height, params.clarity());
        }
        if (params.vignette() > 0) {
            applyVignette(pixels, width, height, params.vignette());
        }

        image.setRGB(0, 0, width, height, pixels, 0, width);
        return png(image);
    }

    /**
     * 以四角平均色为背景色，容差内的像素变透明。适用于白底/纯色背景商品图。
     */
    public static byte[] removeBackground(byte[] data) {
        BufferedImage image = toArgb(data);
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);

        int keyRed = 0;
        int keyGreen = 0;
        int keyBlue = 0;
        int[] corners = {
                pixels[0],
                pixels[width - 1],
                pixels[(height - 1) * width],
                pixels[height * width - 1]
        };
        for (int corner : corners) {
            keyRed += (corner >> 16) & 0xFF;
            keyGreen += (corner >> 8) & 0xFF;
            keyBlue += corner & 0xFF;
        }
        keyRed /= corners.length;
        keyGreen /= corners.length;
        keyBlue /= corners.length;

        double toleranceSquared = CORNER_TOLERANCE * CORNER_TOLERANCE;
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            int red = (pixel >> 16) & 0xFF;
            int green = (pixel >> 8) & 0xFF;
            int blue = pixel & 0xFF;
            double distance = square(red - keyRed) + square(green - keyGreen) + square(blue - keyBlue);
            if (distance <= toleranceSquared) {
                pixels[index] = pixel & 0x00FFFFFF;
            }
        }

        image.setRGB(0, 0, width, height, pixels, 0, width);
        return png(image);
    }

    private static void applyBrightness(int[] pixels, double amount) {
        double factor = 1 + amount;
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            int red = clamp(channel(pixel, 16) * factor);
            int green = clamp(channel(pixel, 8) * factor);
            int blue = clamp(channel(pixel, 0) * factor);
            pixels[index] = pack(pixel, red, green, blue);
        }
    }

    private static void applyContrast(int[] pixels, double amount) {
        double mean = 0;
        for (int pixel : pixels) {
            mean += luma(channel(pixel, 16), channel(pixel, 8), channel(pixel, 0));
        }
        mean /= pixels.length;
        double factor = 1 + amount;
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            int red = clamp(mean + (channel(pixel, 16) - mean) * factor);
            int green = clamp(mean + (channel(pixel, 8) - mean) * factor);
            int blue = clamp(mean + (channel(pixel, 0) - mean) * factor);
            pixels[index] = pack(pixel, red, green, blue);
        }
    }

    private static void applySaturation(int[] pixels, double amount) {
        double factor = 1 + amount;
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            double red = channel(pixel, 16);
            double green = channel(pixel, 8);
            double blue = channel(pixel, 0);
            double luma = luma(red, green, blue);
            pixels[index] = pack(pixel,
                    clamp(luma + (red - luma) * factor),
                    clamp(luma + (green - luma) * factor),
                    clamp(luma + (blue - luma) * factor));
        }
    }

    private static void applySharpness(int[] pixels, int width, int height, double amount) {
        int[] blurred = boxBlur(pixels, width, height, 1);
        double factor = 1 + amount;
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            int blur = blurred[index];
            pixels[index] = pack(pixel,
                    clamp(channel(blur, 16) + (channel(pixel, 16) - channel(blur, 16)) * factor),
                    clamp(channel(blur, 8) + (channel(pixel, 8) - channel(blur, 8)) * factor),
                    clamp(channel(blur, 0) + (channel(pixel, 0) - channel(blur, 0)) * factor));
        }
    }

    private static void applyTone(int[] pixels, double highlights, double shadows) {
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            int red = tone(channel(pixel, 16), highlights, shadows);
            int green = tone(channel(pixel, 8), highlights, shadows);
            int blue = tone(channel(pixel, 0), highlights, shadows);
            pixels[index] = pack(pixel, red, green, blue);
        }
    }

    private static int tone(int value, double highlights, double shadows) {
        double unit = value / 255.0;
        double adjusted = value + shadows * (1 - unit) * 64 + highlights * unit * 64;
        return clamp(adjusted);
    }

    private static void applyWhiteBalance(int[] pixels, double temperature, double tint) {
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            int red = clamp(channel(pixel, 16) + temperature * 28 + tint * 12);
            int green = clamp(channel(pixel, 8) - tint * 20);
            int blue = clamp(channel(pixel, 0) - temperature * 28 + tint * 12);
            pixels[index] = pack(pixel, red, green, blue);
        }
    }

    private static void applyVibrance(int[] pixels, double amount) {
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            double red = channel(pixel, 16);
            double green = channel(pixel, 8);
            double blue = channel(pixel, 0);
            double average = (red + green + blue) / 3.0;
            double chroma = (Math.abs(red - average)
                    + Math.abs(green - average)
                    + Math.abs(blue - average)) / 3.0;
            double weight = amount * (1 - chroma / 128.0);
            pixels[index] = pack(pixel,
                    clamp(red + (red - average) * weight),
                    clamp(green + (green - average) * weight),
                    clamp(blue + (blue - average) * weight));
        }
    }

    private static void applyClarity(int[] pixels, int width, int height, double amount) {
        int[] blurred = boxBlur(pixels, width, height, 2);
        double factor = 0.8 * amount;
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            int blur = blurred[index];
            pixels[index] = pack(pixel,
                    unsharp(channel(pixel, 16), channel(blur, 16), factor),
                    unsharp(channel(pixel, 8), channel(blur, 8), factor),
                    unsharp(channel(pixel, 0), channel(blur, 0), factor));
        }
    }

    private static int unsharp(int value, int blur, double factor) {
        int delta = value - blur;
        if (Math.abs(delta) <= 2) {
            return value;
        }
        return clamp(value + delta * factor);
    }

    private static void applyVignette(int[] pixels, int width, int height, double amount) {
        double centerX = width / 2.0;
        double centerY = height / 2.0;
        double farthest = Math.hypot(centerX, centerY);
        if (farthest <= 0) {
            return;
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double distance = Math.hypot(x - centerX, y - centerY) / farthest;
                double shade = 1 - amount * Math.pow(Math.min(1, distance), 1.6);
                int index = y * width + x;
                int pixel = pixels[index];
                pixels[index] = pack(pixel,
                        clamp(channel(pixel, 16) * shade),
                        clamp(channel(pixel, 8) * shade),
                        clamp(channel(pixel, 0) * shade));
            }
        }
    }

    /**
     * 可分离盒式模糊，只处理 RGB，alpha 原样保留。
     */
    private static int[] boxBlur(int[] pixels, int width, int height, int radius) {
        int[] horizontal = new int[pixels.length];
        int[] result = new int[pixels.length];

        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                long red = 0;
                long green = 0;
                long blue = 0;
                int count = 0;
                for (int offset = -radius; offset <= radius; offset++) {
                    int sample = x + offset;
                    if (sample < 0 || sample >= width) {
                        continue;
                    }
                    int pixel = pixels[row + sample];
                    red += channel(pixel, 16);
                    green += channel(pixel, 8);
                    blue += channel(pixel, 0);
                    count++;
                }
                horizontal[row + x] = pack(0xFF,
                        (int) (red / count), (int) (green / count), (int) (blue / count));
            }
        }

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                long red = 0;
                long green = 0;
                long blue = 0;
                int count = 0;
                for (int offset = -radius; offset <= radius; offset++) {
                    int sample = y + offset;
                    if (sample < 0 || sample >= height) {
                        continue;
                    }
                    int pixel = horizontal[sample * width + x];
                    red += channel(pixel, 16);
                    green += channel(pixel, 8);
                    blue += channel(pixel, 0);
                    count++;
                }
                int original = pixels[y * width + x];
                result[y * width + x] = pack(original,
                        (int) (red / count), (int) (green / count), (int) (blue / count));
            }
        }

        return result;
    }

    private static BufferedImage toArgb(byte[] data) {
        if (data == null || data.length == 0) {
            throw new ToolException("图层图像为空");
        }
        try {
            BufferedImage source = ImageIO.read(new ByteArrayInputStream(data));
            if (source == null) {
                throw new ToolException("无法读取图层图像");
            }
            if (source.getType() == BufferedImage.TYPE_INT_ARGB) {
                return source;
            }
            BufferedImage canvas = new BufferedImage(
                    source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = canvas.createGraphics();
            try {
                graphics.drawImage(source, 0, 0, null);
            } finally {
                graphics.dispose();
            }
            return canvas;
        } catch (IOException exception) {
            throw new ToolException("无法读取图层图像", exception);
        }
    }

    private static byte[] png(BufferedImage image) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", output)) {
                throw new ToolException("PNG 编码失败");
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new ToolException("PNG 编码失败", exception);
        }
    }

    private static int channel(int pixel, int shift) {
        return (pixel >> shift) & 0xFF;
    }

    private static int pack(int pixel, int red, int green, int blue) {
        int alpha = (pixel >>> 24) & 0xFF;
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    private static double luma(double red, double green, double blue) {
        return 0.299 * red + 0.587 * green + 0.114 * blue;
    }

    private static int clamp(double value) {
        return (int) Math.max(0, Math.min(255, Math.round(value)));
    }

    private static double square(double value) {
        return value * value;
    }
}
