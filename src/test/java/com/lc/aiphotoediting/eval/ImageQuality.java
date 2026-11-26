package com.lc.aiphotoediting.eval;

import java.awt.image.BufferedImage;

/**
 * 测试用像素指标：alpha IoU、MAE、PSNR、contain。
 * 只依赖 Java2D，不参与生产代码，便于 CI 里做 Agent 输出回归。
 */
public final class ImageQuality {

    private ImageQuality() {
    }

    /** 两张同尺寸图的 alpha 交并比：都透明视为一致，返回 1。 */
    public static double alphaIou(BufferedImage left, BufferedImage right) {
        requireSameSize(left, right, "alphaIou");
        long intersection = 0;
        long union = 0;
        for (int y = 0; y < left.getHeight(); y++) {
            for (int x = 0; x < left.getWidth(); x++) {
                boolean selectedLeft = alpha(left.getRGB(x, y)) > 0;
                boolean selectedRight = alpha(right.getRGB(x, y)) > 0;
                if (selectedLeft && selectedRight) {
                    intersection++;
                }
                if (selectedLeft || selectedRight) {
                    union++;
                }
            }
        }
        return union == 0 ? 1.0 : (double) intersection / union;
    }

    /** 三通道平均绝对误差，取值 0–255。 */
    public static double mae(BufferedImage left, BufferedImage right) {
        requireSameSize(left, right, "mae");
        long sum = 0;
        long count = 0;
        for (int y = 0; y < left.getHeight(); y++) {
            for (int x = 0; x < left.getWidth(); x++) {
                int leftPixel = left.getRGB(x, y);
                int rightPixel = right.getRGB(x, y);
                for (int shift = 16; shift >= 0; shift -= 8) {
                    sum += Math.abs(channel(leftPixel, shift) - channel(rightPixel, shift));
                    count++;
                }
            }
        }
        return count == 0 ? 0 : (double) sum / count;
    }

    /** 峰值信噪比；两图完全一致时返回正无穷。 */
    public static double psnr(BufferedImage left, BufferedImage right) {
        requireSameSize(left, right, "psnr");
        long squared = 0;
        long count = 0;
        for (int y = 0; y < left.getHeight(); y++) {
            for (int x = 0; x < left.getWidth(); x++) {
                int leftPixel = left.getRGB(x, y);
                int rightPixel = right.getRGB(x, y);
                for (int shift = 16; shift >= 0; shift -= 8) {
                    int difference = channel(leftPixel, shift) - channel(rightPixel, shift);
                    squared += (long) difference * difference;
                    count++;
                }
            }
        }
        if (squared == 0) {
            return Double.POSITIVE_INFINITY;
        }
        double mse = (double) squared / count;
        return 10 * Math.log10(255.0 * 255.0 / mse);
    }

    /** inner 是否原样出现在 outer 中（逐像素精确匹配）。 */
    public static boolean contains(BufferedImage outer, BufferedImage inner) {
        if (inner.getWidth() > outer.getWidth() || inner.getHeight() > outer.getHeight()) {
            return false;
        }
        for (int offsetY = 0; offsetY <= outer.getHeight() - inner.getHeight(); offsetY++) {
            for (int offsetX = 0; offsetX <= outer.getWidth() - inner.getWidth(); offsetX++) {
                if (matches(outer, inner, offsetX, offsetY)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matches(BufferedImage outer, BufferedImage inner,
                                   int offsetX, int offsetY) {
        for (int y = 0; y < inner.getHeight(); y++) {
            for (int x = 0; x < inner.getWidth(); x++) {
                if (outer.getRGB(offsetX + x, offsetY + y) != inner.getRGB(x, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int alpha(int rgb) {
        return rgb >>> 24;
    }

    private static int channel(int rgb, int shift) {
        return (rgb >> shift) & 0xFF;
    }

    private static void requireSameSize(BufferedImage left, BufferedImage right, String metric) {
        if (left.getWidth() != right.getWidth() || left.getHeight() != right.getHeight()) {
            throw new IllegalArgumentException(metric + " 需要同尺寸图片");
        }
    }
}
