package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.tool.ToolException;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Locale;

/**
 * 把处理结果重新编码成用户选择的交付格式。PNG 保留透明；JPG 以白底压平，
 * 避免透明区域在多数看图工具里变成黑底。
 */
public final class BatchEncoder {

    public static final String PNG = "png";
    public static final String JPG = "jpg";

    private BatchEncoder() {
    }

    public static boolean isSupported(String format) {
        return PNG.equals(format) || JPG.equals(format);
    }

    public static byte[] encode(byte[] data, String format) {
        BufferedImage source = decode(data);
        if (PNG.equals(format)) {
            return write(source, "png");
        }
        if (JPG.equals(format)) {
            return write(flatten(source), "jpg");
        }
        throw new ToolException("不支持的导出格式：" + format);
    }

    private static BufferedImage flatten(BufferedImage source) {
        BufferedImage canvas = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = canvas.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return canvas;
    }

    private static BufferedImage decode(byte[] data) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
            if (image == null) {
                throw new ToolException("无法读取处理结果");
            }
            return image;
        } catch (IOException exception) {
            throw new ToolException("无法读取处理结果");
        }
    }

    private static byte[] write(BufferedImage image, String format) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, format.toLowerCase(Locale.ROOT), output)) {
                throw new ToolException("导出编码失败：" + format);
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new ToolException("导出编码失败：" + format);
        }
    }
}
