package com.lc.aiphotoediting.pixels;

import com.lc.aiphotoediting.selection.MaskOps;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

/**
 * 拆层与提升图层用到的像素操作：按遮罩抠图、打孔、外扩、补洞与遮罩哈希。
 * 遮罩统一为画布尺寸的灰度图，0 表示未选中。
 */
public final class SplitPixels {

    private static final int[] BLUR_RADII = {24, 12, 5};

    private SplitPixels() {
    }

    public record Cut(byte[] png, int x, int y, int width, int height) {
    }

    /**
     * 按遮罩抠出物体，裁到外接框。遮罩为空时返回 empty。
     */
    public static Optional<Cut> cut(byte[] source, BufferedImage mask) {
        BufferedImage image = argb(source);
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (sample(mask, x, y) == 0) {
                    continue;
                }
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
            }
        }
        if (maxX < 0) {
            return Optional.empty();
        }

        int width = maxX - minX + 1;
        int height = maxY - minY + 1;
        BufferedImage cropped = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = image.getRGB(x + minX, y + minY);
                int alpha = ((pixel >>> 24) & 0xFF) * sample(mask, x + minX, y + minY) / 255;
                cropped.setRGB(x, y, (alpha << 24) | (pixel & 0x00FFFFFF));
            }
        }
        return Optional.of(new Cut(MaskOps.png(cropped), minX, minY, width, height));
    }

    /**
     * 把画布遮罩覆盖到的像素打成透明；x/y 是图层在画布上的原点。
     */
    public static byte[] punch(byte[] source, BufferedImage mask, double x, double y) {
        BufferedImage image = argb(source);
        int offsetX = (int) Math.round(x);
        int offsetY = (int) Math.round(y);
        BufferedImage punched = new BufferedImage(
                image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int py = 0; py < image.getHeight(); py++) {
            for (int px = 0; px < image.getWidth(); px++) {
                int pixel = image.getRGB(px, py);
                int alpha = (pixel >>> 24) & 0xFF;
                int covered = sample(mask, px + offsetX, py + offsetY);
                if (covered > 0) {
                    alpha = alpha * (255 - covered) / 255;
                }
                punched.setRGB(px, py, (alpha << 24) | (pixel & 0x00FFFFFF));
            }
        }
        return MaskOps.png(punched);
    }

    /**
     * 外扩主体轮廓，避免背景上残留一圈主体边缘。
     */
    public static BufferedImage expand(BufferedImage mask) {
        int radius = Math.max(8, Math.min(mask.getWidth(), mask.getHeight()) / 64);
        return MaskOps.dilate(mask, radius);
    }

    /**
     * 遮罩灰度内容的 SHA-256 前 16 位，用于提升图层的幂等键。
     */
    public static String maskHash(BufferedImage mask) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] row = new byte[mask.getWidth()];
            for (int y = 0; y < mask.getHeight(); y++) {
                for (int x = 0; x < mask.getWidth(); x++) {
                    row[x] = (byte) sample(mask, x, y);
                }
                digest.update(row);
            }
            String hex = HexFormat.of().formatHex(digest.digest());
            return hex.substring(0, 16);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    /**
     * 洞内每个像素取最近洞外像素的颜色（多源 BFS），再按由粗到细的多级模糊抹平接缝。
     * 相比整洞铺同一平均色，能保留天空渐变、木纹等背景的局部走向，模型修补时更自然。
     * 洞外像素保持原样，供后续模型修补前使用。
     */
    public static byte[] fillBackground(byte[] source, BufferedImage mask) {
        BufferedImage image = argb(source);
        int width = image.getWidth();
        int height = image.getHeight();
        int total = width * height;
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);

        boolean[] hole = new boolean[total];
        boolean[] reached = new boolean[total];
        int[] colors = new int[total];
        int[] queue = new int[total];
        int head = 0;
        int tail = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                hole[index] = sample(mask, x, y) > 0;
                if (!hole[index]) {
                    reached[index] = true;
                    colors[index] = pixels[index];
                    queue[tail++] = index;
                }
            }
        }
        if (tail == 0) {
            return MaskOps.png(image);
        }

        while (head < tail) {
            int index = queue[head++];
            int x = index % width;
            int y = index / width;
            if (x > 0) {
                tail = spread(index - 1, index, hole, reached, colors, queue, tail);
            }
            if (x + 1 < width) {
                tail = spread(index + 1, index, hole, reached, colors, queue, tail);
            }
            if (y > 0) {
                tail = spread(index - width, index, hole, reached, colors, queue, tail);
            }
            if (y + 1 < height) {
                tail = spread(index + width, index, hole, reached, colors, queue, tail);
            }
        }

        BufferedImage patched = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        patched.setRGB(0, 0, width, height, colors, 0, width);

        for (int radius : BLUR_RADII) {
            BufferedImage blurred = boxBlur(patched, radius);
            patched = composite(blurred, patched, mask);
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (sample(mask, x, y) == 0) {
                    patched.setRGB(x, y, image.getRGB(x, y));
                }
            }
        }
        return MaskOps.png(patched);
    }

    private static int spread(int index, int from, boolean[] hole, boolean[] reached,
                              int[] colors, int[] queue, int tail) {
        if (!hole[index] || reached[index]) {
            return tail;
        }
        reached[index] = true;
        colors[index] = colors[from];
        queue[tail++] = index;
        return tail;
    }

    /**
     * 可分离盒式模糊，重复三次近似高斯。
     */
    private static BufferedImage boxBlur(BufferedImage source, int radius) {
        if (radius <= 0) {
            return copy(source);
        }
        BufferedImage current = copy(source);
        for (int pass = 0; pass < 3; pass++) {
            current = blurPass(current, radius, true);
            current = blurPass(current, radius, false);
        }
        return current;
    }

    private static BufferedImage blurPass(BufferedImage source, int radius, boolean horizontal) {
        int width = source.getWidth();
        int height = source.getHeight();
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int window = radius * 2 + 1;
        int length = horizontal ? width : height;
        int lines = horizontal ? height : width;

        for (int line = 0; line < lines; line++) {
            long alpha = 0;
            long red = 0;
            long green = 0;
            long blue = 0;
            for (int offset = -radius; offset <= radius; offset++) {
                int pixel = pixelAt(source, horizontal, line, clamp(offset, 0, length - 1));
                alpha += (pixel >>> 24) & 0xFF;
                red += (pixel >> 16) & 0xFF;
                green += (pixel >> 8) & 0xFF;
                blue += pixel & 0xFF;
            }
            for (int index = 0; index < length; index++) {
                int pixel = ((int) (alpha / window) << 24)
                        | ((int) (red / window) << 16)
                        | ((int) (green / window) << 8)
                        | (int) (blue / window);
                if (horizontal) {
                    output.setRGB(index, line, pixel);
                } else {
                    output.setRGB(line, index, pixel);
                }

                int leaving = pixelAt(source, horizontal, line,
                        clamp(index - radius, 0, length - 1));
                int entering = pixelAt(source, horizontal, line,
                        clamp(index + radius + 1, 0, length - 1));
                alpha += ((entering >>> 24) & 0xFF) - ((leaving >>> 24) & 0xFF);
                red += ((entering >> 16) & 0xFF) - ((leaving >> 16) & 0xFF);
                green += ((entering >> 8) & 0xFF) - ((leaving >> 8) & 0xFF);
                blue += (entering & 0xFF) - (leaving & 0xFF);
            }
        }
        return output;
    }

    private static int pixelAt(BufferedImage image, boolean horizontal, int line, int index) {
        return horizontal ? image.getRGB(index, line) : image.getRGB(line, index);
    }

    /**
     * 以遮罩为 alpha，把 over 合成到 under 上；遮罩为 0 时保留 under。
     */
    private static BufferedImage composite(BufferedImage over, BufferedImage under,
                                           BufferedImage mask) {
        int width = under.getWidth();
        int height = under.getHeight();
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int alpha = sample(mask, x, y);
                output.setRGB(x, y, alpha == 0
                        ? under.getRGB(x, y)
                        : alpha == 255 ? over.getRGB(x, y)
                        : blend(under.getRGB(x, y), over.getRGB(x, y), alpha / 255.0));
            }
        }
        return output;
    }

    private static int blend(int before, int after, double ratio) {
        int inverse = (int) Math.round(255 * (1 - ratio));
        int weight = 255 - inverse;
        int alpha = (((before >>> 24) & 0xFF) * inverse + ((after >>> 24) & 0xFF) * weight) / 255;
        int red = (((before >> 16) & 0xFF) * inverse + ((after >> 16) & 0xFF) * weight) / 255;
        int green = (((before >> 8) & 0xFF) * inverse + ((after >> 8) & 0xFF) * weight) / 255;
        int blue = ((before & 0xFF) * inverse + (after & 0xFF) * weight) / 255;
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    private static BufferedImage copy(BufferedImage source) {
        BufferedImage copy = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = copy.createGraphics();
        try {
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return copy;
    }

    private static BufferedImage argb(byte[] data) {
        BufferedImage image = MaskOps.decode(data);
        if (image.getType() == BufferedImage.TYPE_INT_ARGB) {
            return image;
        }
        BufferedImage converted = new BufferedImage(
                image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = converted.createGraphics();
        try {
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return converted;
    }

    private static int sample(BufferedImage mask, int x, int y) {
        if (x < 0 || y < 0 || x >= mask.getWidth() || y >= mask.getHeight()) {
            return 0;
        }
        return mask.getRaster().getSample(x, y, 0);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
