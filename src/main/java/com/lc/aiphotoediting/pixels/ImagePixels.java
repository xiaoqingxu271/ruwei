package com.lc.aiphotoediting.pixels;

import com.lc.aiphotoediting.tool.ToolException;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 纯 Java 像素工具：十一参调色与边缘连通抠图。只处理 8 位 sRGB，输出 PNG 并保留 alpha。
 */
public final class ImagePixels {

    /** 与相邻背景像素的容差：允许颜色沿渐变缓慢过渡。 */
    private static final int LOCAL_TOLERANCE_SQ = 24 * 24;
    /** 与任意边缘背景样本的容差：限制渐变只能停留在背景色域内，避免顺着柔边吃进主体。 */
    private static final int KEY_TOLERANCE_SQ = 44 * 44;
    private static final int PALETTE_BITS = 4;
    private static final int PALETTE_SIZE = 1 << (3 * PALETTE_BITS);
    private static final int PALETTE_MASK = (1 << PALETTE_BITS) - 1;
    /** 连通生长移除超过该比例时视为可能吃进主体，改用保守兜底。 */
    private static final double GUARD_RATIO = 0.93;
    /** 兜底结果比连通生长少移除这么多（占比）时，才认为确实发生了误吃。 */
    private static final double GUARD_MARGIN = 0.15;
    private static final int CORNER_TOLERANCE = 28;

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
     * 从图像边缘出发做连通生长：相邻像素颜色接近即视为背景，遇到纹理边界时
     * 再与边缘样本色比较，因此渐变、阴影和多种背景色都能处理；主体内部即使
     * 与背景同色也不会被挖掉。适用于主体不贴边的商品图与场景图。
     */
    public static byte[] removeBackground(byte[] data) {
        BufferedImage image = toArgb(data);
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);

        boolean[] background = new boolean[pixels.length];
        int[] palette = new int[PALETTE_SIZE];
        boolean[] hasPalette = new boolean[PALETTE_SIZE];
        int[] queue = new int[pixels.length];
        int head = 0;
        int tail = 0;

        for (int x = 0; x < width; x++) {
            tail = seed(x, pixels, background, palette, hasPalette, queue, tail);
            tail = seed((height - 1) * width + x, pixels, background, palette, hasPalette, queue, tail);
        }
        for (int y = 0; y < height; y++) {
            tail = seed(y * width, pixels, background, palette, hasPalette, queue, tail);
            tail = seed(y * width + width - 1, pixels, background, palette, hasPalette, queue, tail);
        }

        while (head < tail) {
            int index = queue[head++];
            int x = index % width;
            int y = index / width;
            if (x > 0) {
                tail = grow(index - 1, index, pixels, background, palette, hasPalette, queue, tail);
            }
            if (x + 1 < width) {
                tail = grow(index + 1, index, pixels, background, palette, hasPalette, queue, tail);
            }
            if (y > 0) {
                tail = grow(index - width, index, pixels, background, palette, hasPalette, queue, tail);
            }
            if (y + 1 < height) {
                tail = grow(index + width, index, pixels, background, palette, hasPalette, queue, tail);
            }
        }

        boolean[] cut = background;
        int removed = count(background);
        if (removed > pixels.length * GUARD_RATIO) {
            // 颜色接近的低对比柔边会让生长一路吃进主体（白杯配亮背景等）。
            // 移除面积异常大、且四角键色确实圈出了一块主体时，退回保守结果，
            // 宁可留一点背景也不丢主体；多色背景下图不了键色（移除太少），仍用生长结果。
            boolean[] keyed = cornerKey(pixels, width, height);
            int keyRemoved = count(keyed);
            boolean keyFindsSubject = keyRemoved >= pixels.length * 0.3;
            if (keyFindsSubject && keyRemoved < removed - pixels.length * GUARD_MARGIN) {
                cut = keyed;
            }
        }

        for (int index = 0; index < pixels.length; index++) {
            if (cut[index] || (pixels[index] >>> 24) == 0) {
                pixels[index] &= 0x00FFFFFF;
            }
        }

        image.setRGB(0, 0, width, height, pixels, 0, width);
        return png(image);
    }

    private static int count(boolean[] mask) {
        int total = 0;
        for (boolean value : mask) {
            if (value) {
                total++;
            }
        }
        return total;
    }

    /** 兜底：四角平均色的键色抠图，对白底商品图稳定，但处理不了多色背景。 */
    private static boolean[] cornerKey(int[] pixels, int width, int height) {
        int red = 0;
        int green = 0;
        int blue = 0;
        int[] corners = {
                pixels[0],
                pixels[width - 1],
                pixels[(height - 1) * width],
                pixels[height * width - 1]
        };
        for (int corner : corners) {
            red += (corner >> 16) & 0xFF;
            green += (corner >> 8) & 0xFF;
            blue += corner & 0xFF;
        }
        red /= corners.length;
        green /= corners.length;
        blue /= corners.length;
        int key = 0xFF000000 | (red << 16) | (green << 8) | blue;
        boolean[] mask = new boolean[pixels.length];
        int tolerance = CORNER_TOLERANCE * CORNER_TOLERANCE;
        for (int index = 0; index < pixels.length; index++) {
            mask[index] = squareDistance(pixels[index], key) <= tolerance;
        }
        return mask;
    }

    /** 边缘像素直接作为背景种子，同时记入边缘样本色。 */
    private static int seed(int index, int[] pixels, boolean[] background,
                            int[] palette, boolean[] hasPalette, int[] queue, int tail) {
        if (!background[index]) {
            background[index] = true;
            queue[tail++] = index;
        }
        int bin = binOf(pixels[index]);
        if (!hasPalette[bin] && (pixels[index] >>> 24) > 0) {
            hasPalette[bin] = true;
            palette[bin] = pixels[index];
        }
        return tail;
    }

    /**
     * 与已确认的背景相邻，且颜色既贴近相邻像素、又不超出边缘样本色域时才扩散。
     * 两个条件缺一不可：只看局部会顺着柔和边缘吃进主体，只看色域会挖掉主体内部
     * 与背景同色的区域。
     */
    private static int grow(int index, int from, int[] pixels, boolean[] background,
                            int[] palette, boolean[] hasPalette, int[] queue, int tail) {
        if (background[index]) {
            return tail;
        }
        int pixel = pixels[index];
        boolean isBackground = (pixel >>> 24) == 0
                || (squareDistance(pixel, pixels[from]) <= LOCAL_TOLERANCE_SQ
                && nearPalette(pixel, palette, hasPalette));
        if (isBackground) {
            background[index] = true;
            queue[tail++] = index;
        }
        return tail;
    }

    private static boolean nearPalette(int pixel, int[] palette, boolean[] hasPalette) {
        int red = (pixel >> 16) & 0xFF;
        int green = (pixel >> 8) & 0xFF;
        int blue = pixel & 0xFF;
        int redBin = red >> (8 - PALETTE_BITS);
        int greenBin = green >> (8 - PALETTE_BITS);
        int blueBin = blue >> (8 - PALETTE_BITS);
        for (int dr = -1; dr <= 1; dr++) {
            int r = redBin + dr;
            if (r < 0 || r > PALETTE_MASK) {
                continue;
            }
            for (int dg = -1; dg <= 1; dg++) {
                int g = greenBin + dg;
                if (g < 0 || g > PALETTE_MASK) {
                    continue;
                }
                for (int db = -1; db <= 1; db++) {
                    int b = blueBin + db;
                    if (b < 0 || b > PALETTE_MASK) {
                        continue;
                    }
                    int bin = (r << (2 * PALETTE_BITS)) | (g << PALETTE_BITS) | b;
                    if (hasPalette[bin]
                            && squareDistance(pixel, palette[bin]) <= KEY_TOLERANCE_SQ) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static int binOf(int pixel) {
        int red = ((pixel >> 16) & 0xFF) >> (8 - PALETTE_BITS);
        int green = ((pixel >> 8) & 0xFF) >> (8 - PALETTE_BITS);
        int blue = (pixel & 0xFF) >> (8 - PALETTE_BITS);
        return (red << (2 * PALETTE_BITS)) | (green << PALETTE_BITS) | blue;
    }

    private static int squareDistance(int first, int second) {
        int red = ((first >> 16) & 0xFF) - ((second >> 16) & 0xFF);
        int green = ((first >> 8) & 0xFF) - ((second >> 8) & 0xFF);
        int blue = (first & 0xFF) - (second & 0xFF);
        return red * red + green * green + blue * blue;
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
}
