package com.lc.aiphotoediting.provider;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;

/**
 * Provider 共用的图片处理：解码、按目标画幅缩放裁切、PNG 编码、Data URI。
 */
final class ImageOps {

    /**
     * 放大后的像素上限：一张 ARGB 图约 4 字节/像素，60M 像素已接近 240 MB，
     * 再叠加解码副本和编码缓冲，超过后很容易在容器里 OOM。
     */
    static final long MAX_UPSCALE_PIXELS = 60_000_000L;

    private ImageOps() {
    }

    static boolean upscaleFits(int width, int height, int scale) {
        return (long) width * height * scale * scale <= MAX_UPSCALE_PIXELS;
    }

    /**
     * 把模型返回的图片缩放到目标宽高。先等比放大到刚好覆盖目标，再居中裁切，避免出现黑边。
     */
    static byte[] normalize(byte[] data, int targetWidth, int targetHeight) {
        if (targetWidth <= 0 || targetHeight <= 0) {
            throw new IllegalArgumentException("目标画幅必须为正数");
        }

        BufferedImage source = decode(data);
        double scale = Math.max(
                (double) targetWidth / source.getWidth(),
                (double) targetHeight / source.getHeight());
        int scaledWidth = Math.max(targetWidth, (int) Math.round(source.getWidth() * scale));
        int scaledHeight = Math.max(targetHeight, (int) Math.round(source.getHeight() * scale));

        BufferedImage canvas = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = graphics(canvas);
        try {
            int offsetX = (scaledWidth - targetWidth) / 2;
            int offsetY = (scaledHeight - targetHeight) / 2;
            graphics.drawImage(source, -offsetX, -offsetY, scaledWidth, scaledHeight, null);
        } finally {
            graphics.dispose();
        }
        return png(canvas);
    }

    static byte[] resize(byte[] data, int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("目标画幅必须为正数");
        }
        BufferedImage source = decode(data);
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = graphics(canvas);
        try {
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return png(canvas);
    }

    static BufferedImage decode(byte[] data) {
        if (data == null || data.length == 0) {
            throw new ProviderException("图片内容为空");
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
            if (image == null) {
                throw new ProviderException("无法解析模型返回的图片");
            }
            return image;
        } catch (IOException exception) {
            throw new ProviderException("无法解析模型返回的图片", exception);
        }
    }

    static byte[] png(BufferedImage image) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", output)) {
                throw new ProviderException("PNG 编码失败");
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new ProviderException("PNG 编码失败", exception);
        }
    }

    static String dataUri(byte[] image) {
        return "data:" + mimeType(image) + ";base64," + Base64.getEncoder().encodeToString(image);
    }

    private static String mimeType(byte[] image) {
        if (image.length >= 8
                && (image[0] & 0xFF) == 0x89
                && image[1] == 'P' && image[2] == 'N' && image[3] == 'G') {
            return "image/png";
        }
        if (image.length >= 3
                && (image[0] & 0xFF) == 0xFF && (image[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        if (image.length >= 12
                && image[0] == 'R' && image[1] == 'I' && image[2] == 'F' && image[3] == 'F'
                && image[8] == 'W' && image[9] == 'E' && image[10] == 'B' && image[11] == 'P') {
            return "image/webp";
        }
        return "image/png";
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        return graphics;
    }
}
