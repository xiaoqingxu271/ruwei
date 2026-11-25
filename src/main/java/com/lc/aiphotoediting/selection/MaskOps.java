package com.lc.aiphotoediting.selection;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.BasicStroke;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * 选区遮罩的像素运算：点选/笔刷栅格化、并集、裁切、羽化与按遮罩合成。
 * 遮罩统一用灰度图（TYPE_BYTE_GRAY，0–255）；存成素材时转成半透明着色 PNG。
 */
public final class MaskOps {

    public static final Color SELECTION_COLOR = new Color(95, 152, 173);
    private static final int COLOR_TOLERANCE = 32;
    private static final double MIN_REGION_RATIO = 0.0002;

    private MaskOps() {
    }

    public static BufferedImage empty(int width, int height) {
        return new BufferedImage(Math.max(1, width), Math.max(1, height),
                BufferedImage.TYPE_BYTE_GRAY);
    }

    /**
     * 点选：从点击点做颜色容差泛洪；区域太小时用圆圈兜底，保证总能看到选区。
     */
    public static BufferedImage selectPoints(byte[] source, List<Point2D.Double> points) {
        BufferedImage image = decode(source);
        int width = image.getWidth();
        int height = image.getHeight();
        BufferedImage mask = empty(width, height);
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        boolean[] visited = new boolean[width * height];
        int minimumRegion = Math.max(32, (int) Math.round(width * (double) height * MIN_REGION_RATIO));

        for (Point2D.Double point : points) {
            int seedX = clamp((int) Math.round(point.x * width), 0, width - 1);
            int seedY = clamp((int) Math.round(point.y * height), 0, height - 1);
            int seed = seedY * width + seedX;
            if (visited[seed]) {
                continue;
            }
            int region = flood(pixels, visited, mask, width, height, seedX, seedY);
            if (region < minimumRegion) {
                drawCircle(mask, seedX, seedY,
                        Math.max(16, (int) Math.round(Math.min(width, height) * 0.16)));
            }
        }
        return mask;
    }

    /**
     * 笔刷：3 个点以上先闭合成面，再描圆头轮廓带；单点画圆点。
     */
    public static BufferedImage selectStrokes(int width, int height,
                                              List<List<Point2D.Double>> strokes,
                                              double radius, BufferedImage base) {
        BufferedImage mask = empty(width, height);
        if (base != null) {
            mask.getGraphics().drawImage(base, 0, 0, null);
        }
        Graphics2D graphics = mask.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_OFF);
            graphics.setColor(Color.WHITE);
            int brush = Math.max(2, (int) Math.round(Math.min(width, height) * radius));
            float dotRadius = brush / 2f;
            for (List<Point2D.Double> stroke : strokes) {
                if (stroke == null || stroke.isEmpty()) {
                    continue;
                }
                double[][] pixels = new double[stroke.size()][2];
                for (int index = 0; index < stroke.size(); index++) {
                    Point2D.Double point = stroke.get(index);
                    pixels[index][0] = clamp(point.x, 0, 1) * width;
                    pixels[index][1] = clamp(point.y, 0, 1) * height;
                }
                if (pixels.length == 1) {
                    graphics.fillOval(
                            (int) Math.round(pixels[0][0] - dotRadius),
                            (int) Math.round(pixels[0][1] - dotRadius),
                            brush, brush);
                    continue;
                }
                if (pixels.length > 2) {
                    Path2D path = new Path2D.Double();
                    path.moveTo(pixels[0][0], pixels[0][1]);
                    for (int index = 1; index < pixels.length; index++) {
                        path.lineTo(pixels[index][0], pixels[index][1]);
                    }
                    path.closePath();
                    graphics.fill(path);
                }
                graphics.setStroke(new BasicStroke(brush, BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                Path2D line = new Path2D.Double();
                line.moveTo(pixels[0][0], pixels[0][1]);
                for (int index = 1; index < pixels.length; index++) {
                    line.lineTo(pixels[index][0], pixels[index][1]);
                }
                graphics.draw(line);
                for (double[] pixel : pixels) {
                    graphics.fillOval(
                            (int) Math.round(pixel[0] - dotRadius),
                            (int) Math.round(pixel[1] - dotRadius),
                            brush, brush);
                }
            }
        } finally {
            graphics.dispose();
        }
        return mask;
    }

    public static BufferedImage union(BufferedImage left, BufferedImage right) {
        int width = Math.max(left.getWidth(), right.getWidth());
        int height = Math.max(left.getHeight(), right.getHeight());
        BufferedImage merged = empty(width, height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int value = Math.max(sample(left, x, y), sample(right, x, y));
                if (value > 0) {
                    merged.getRaster().setSample(x, y, 0, value);
                }
            }
        }
        return merged;
    }

    /**
     * 选区可视化：选中处覆盖主题色，其余全透明；编辑时再取 alpha 还原灰度遮罩。
     */
    public static byte[] overlayPng(BufferedImage mask) {
        BufferedImage overlay = new BufferedImage(
                mask.getWidth(), mask.getHeight(), BufferedImage.TYPE_INT_ARGB);
        int color = SELECTION_COLOR.getRGB() & 0x00FFFFFF;
        for (int y = 0; y < mask.getHeight(); y++) {
            for (int x = 0; x < mask.getWidth(); x++) {
                int value = sample(mask, x, y);
                overlay.setRGB(x, y, value == 0 ? 0 : (value << 24) | color);
            }
        }
        return png(overlay);
    }

    public static BufferedImage fromOverlay(byte[] png) {
        BufferedImage image = decode(png);
        BufferedImage mask = empty(image.getWidth(), image.getHeight());
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int alpha = image.getRGB(x, y) >>> 24;
                if (alpha > 0) {
                    mask.getRaster().setSample(x, y, 0, alpha);
                }
            }
        }
        return mask;
    }

    /**
     * 把画布遮罩裁到图层本地坐标；图层旋转/缩放暂按包围盒近似。
     */
    public static BufferedImage forLayer(BufferedImage canvasMask, int x, int y,
                                         int width, int height) {
        BufferedImage local = empty(width, height);
        for (int localY = 0; localY < height; localY++) {
            int canvasY = localY + y;
            if (canvasY < 0 || canvasY >= canvasMask.getHeight()) {
                continue;
            }
            for (int localX = 0; localX < width; localX++) {
                int canvasX = localX + x;
                if (canvasX < 0 || canvasX >= canvasMask.getWidth()) {
                    continue;
                }
                int value = sample(canvasMask, canvasX, canvasY);
                if (value > 0) {
                    local.getRaster().setSample(localX, localY, 0, value);
                }
            }
        }
        return local;
    }

    /**
     * 只把编辑结果合成进遮罩：选区外保持原图字节，羽化让边缘过渡自然。
     */
    public static BufferedImage applyMasked(byte[] source, byte[] edited,
                                            BufferedImage mask, int featherRadius) {
        BufferedImage original = decode(source);
        BufferedImage result = decode(edited);
        if (result.getWidth() != original.getWidth()
                || result.getHeight() != original.getHeight()) {
            result = scale(result, original.getWidth(), original.getHeight());
        }
        BufferedImage feathered = featherRadius > 0 ? blur(mask, featherRadius) : mask;
        BufferedImage output = new BufferedImage(
                original.getWidth(), original.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < original.getHeight(); y++) {
            for (int x = 0; x < original.getWidth(); x++) {
                int before = original.getRGB(x, y);
                int after = result.getRGB(x, y);
                int alpha = sample(feathered, x, y);
                output.setRGB(x, y, alpha == 0 ? before : alpha == 255 ? after
                        : blend(before, after, alpha / 255.0));
            }
        }
        return output;
    }

    public static BufferedImage dilate(BufferedImage mask, int radius) {
        BufferedImage grown = empty(mask.getWidth(), mask.getHeight());
        if (radius <= 0) {
            grown.getGraphics().drawImage(mask, 0, 0, null);
            return grown;
        }
        int radiusSquared = radius * radius;
        for (int y = 0; y < mask.getHeight(); y++) {
            for (int x = 0; x < mask.getWidth(); x++) {
                if (sample(mask, x, y) == 0) {
                    continue;
                }
                for (int dy = -radius; dy <= radius; dy++) {
                    int targetY = y + dy;
                    if (targetY < 0 || targetY >= mask.getHeight()) {
                        continue;
                    }
                    for (int dx = -radius; dx <= radius; dx++) {
                        int targetX = x + dx;
                        if (targetX < 0 || targetX >= mask.getWidth()
                                || dx * dx + dy * dy > radiusSquared) {
                            continue;
                        }
                        grown.getRaster().setSample(targetX, targetY, 0, 255);
                    }
                }
            }
        }
        return grown;
    }

    /**
     * 没有选区时按图层透明通道生成遮罩，保证透明区域不被改写。
     */
    public static BufferedImage alphaMask(byte[] source) {
        BufferedImage image = decode(source);
        BufferedImage mask = empty(image.getWidth(), image.getHeight());
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int alpha = image.getRGB(x, y) >>> 24;
                if (alpha > 0) {
                    mask.getRaster().setSample(x, y, 0, alpha);
                }
            }
        }
        return mask;
    }

    public static boolean isEmpty(BufferedImage mask) {
        for (int y = 0; y < mask.getHeight(); y++) {
            for (int x = 0; x < mask.getWidth(); x++) {
                if (sample(mask, x, y) > 0) {
                    return false;
                }
            }
        }
        return true;
    }

    public static BufferedImage decode(byte[] png) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) {
                throw new IllegalArgumentException("无法读取图片");
            }
            return image;
        } catch (IOException exception) {
            throw new IllegalArgumentException("无法读取图片", exception);
        }
    }

    public static byte[] png(BufferedImage image) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", output)) {
                throw new IllegalStateException("PNG 编码失败");
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("PNG 编码失败", exception);
        }
    }

    private static int flood(int[] pixels, boolean[] visited, BufferedImage mask,
                             int width, int height, int seedX, int seedY) {
        int target = pixels[seedY * width + seedX];
        int[] stack = new int[width * height];
        int top = 0;
        int count = 0;
        int seed = seedY * width + seedX;
        stack[top++] = seed;
        visited[seed] = true;

        while (top > 0) {
            int index = stack[--top];
            int x = index % width;
            int y = index / width;
            mask.getRaster().setSample(x, y, 0, 255);
            count++;
            if (x > 0) {
                top = visit(pixels, visited, stack, top, index - 1, target);
            }
            if (x < width - 1) {
                top = visit(pixels, visited, stack, top, index + 1, target);
            }
            if (y > 0) {
                top = visit(pixels, visited, stack, top, index - width, target);
            }
            if (y < height - 1) {
                top = visit(pixels, visited, stack, top, index + width, target);
            }
        }
        return count;
    }

    private static int visit(int[] pixels, boolean[] visited, int[] stack,
                             int top, int index, int target) {
        if (visited[index] || distance(pixels[index], target) > COLOR_TOLERANCE) {
            return top;
        }
        visited[index] = true;
        stack[top] = index;
        return top + 1;
    }

    private static int distance(int left, int right) {
        return Math.max(
                Math.max(Math.abs(((left >>> 24) & 0xFF) - ((right >>> 24) & 0xFF)),
                        Math.abs(((left >>> 16) & 0xFF) - ((right >>> 16) & 0xFF))),
                Math.max(Math.abs(((left >>> 8) & 0xFF) - ((right >>> 8) & 0xFF)),
                        Math.abs((left & 0xFF) - (right & 0xFF))));
    }

    private static void drawCircle(BufferedImage mask, int centerX, int centerY, int radius) {
        int radiusSquared = radius * radius;
        for (int dy = -radius; dy <= radius; dy++) {
            int y = centerY + dy;
            if (y < 0 || y >= mask.getHeight()) {
                continue;
            }
            for (int dx = -radius; dx <= radius; dx++) {
                int x = centerX + dx;
                if (x < 0 || x >= mask.getWidth() || dx * dx + dy * dy > radiusSquared) {
                    continue;
                }
                mask.getRaster().setSample(x, y, 0, 255);
            }
        }
    }

    private static BufferedImage blur(BufferedImage mask, int radius) {
        int width = mask.getWidth();
        int height = mask.getHeight();
        int[] horizontal = new int[width * height];
        int window = radius * 2 + 1;
        for (int y = 0; y < height; y++) {
            int sum = 0;
            for (int x = -radius; x <= radius; x++) {
                sum += sample(mask, clamp(x, 0, width - 1), y);
            }
            for (int x = 0; x < width; x++) {
                horizontal[y * width + x] = sum / window;
                sum -= sample(mask, clamp(x - radius, 0, width - 1), y);
                sum += sample(mask, clamp(x + radius + 1, 0, width - 1), y);
            }
        }
        BufferedImage blurred = empty(width, height);
        for (int x = 0; x < width; x++) {
            int sum = 0;
            for (int y = -radius; y <= radius; y++) {
                sum += horizontal[clamp(y, 0, height - 1) * width + x];
            }
            for (int y = 0; y < height; y++) {
                int value = sum / window;
                if (value > 0) {
                    blurred.getRaster().setSample(x, y, 0, value);
                }
                sum -= horizontal[clamp(y - radius, 0, height - 1) * width + x];
                sum += horizontal[clamp(y + radius + 1, 0, height - 1) * width + x];
            }
        }
        return blurred;
    }

    private static BufferedImage scale(BufferedImage source, int width, int height) {
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = scaled.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return scaled;
    }

    private static int blend(int before, int after, double ratio) {
        int inverse = (int) Math.round(255 * (1 - ratio));
        int weight = 255 - inverse;
        int alpha = (((before >>> 24) & 0xFF) * inverse + ((after >>> 24) & 0xFF) * weight) / 255;
        int red = (((before >>> 16) & 0xFF) * inverse + ((after >>> 16) & 0xFF) * weight) / 255;
        int green = (((before >>> 8) & 0xFF) * inverse + ((after >>> 8) & 0xFF) * weight) / 255;
        int blue = ((before & 0xFF) * inverse + (after & 0xFF) * weight) / 255;
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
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

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
