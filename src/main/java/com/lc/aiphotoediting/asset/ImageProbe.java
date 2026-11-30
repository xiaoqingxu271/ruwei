package com.lc.aiphotoediting.asset;

import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * 以实际解码结果判断格式，不采信文件扩展名。
 */
@Component
public class ImageProbe {

    public static final int MAX_FILE_BYTES = 20 * 1024 * 1024;
    public static final int MAX_PIXELS = 50_000_000;
    public static final int MIN_SIDE = 32;

    /**
     * 处理器产出（抠图、调色、超分、扩图）不走上传限制：解码放大后的 PNG 可以超过 20 MB，
     * 像素上限与 {@code ImageOps.MAX_UPSCALE_PIXELS} 对齐（6000 万）。字节上限仍存在，
     * 避免异常大的编码结果进对象存储。
     */
    public static final int MAX_OUTPUT_BYTES = 256 * 1024 * 1024;
    public static final long MAX_OUTPUT_PIXELS = 60_000_000L;

    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "JPEG", "image/jpeg",
            "PNG", "image/png",
            "WEBP", "image/webp");

    private static final Map<String, String> EXTENSIONS = Map.of(
            "JPEG", "jpg",
            "PNG", "png",
            "WEBP", "webp");

    public ImageMeta probe(byte[] data) {
        return probe(data, MAX_FILE_BYTES, MAX_PIXELS);
    }

    /**
     * 校验处理器产出：只限制编码结果字节数与像素总量，不套用 20 MB 上传上限。
     */
    public ImageMeta probeGenerated(byte[] data) {
        return probe(data, MAX_OUTPUT_BYTES, MAX_OUTPUT_PIXELS);
    }

    private ImageMeta probe(byte[] data, int maxBytes, long maxPixels) {
        if (data == null || data.length == 0) {
            throw new ImageRejectedException("文件为空");
        }
        if (data.length > maxBytes) {
            throw new ImageRejectedException(maxBytes == MAX_FILE_BYTES
                    ? "文件超过 20 MB 上限"
                    : "处理结果超过 256 MB 上限");
        }

        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            if (input == null) {
                throw new ImageRejectedException("文件已损坏或不是受支持的图片");
            }

            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new ImageRejectedException("文件已损坏或不是受支持的图片");
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = reader.getFormatName().toUpperCase(Locale.ROOT);
                if (!CONTENT_TYPES.containsKey(format)) {
                    throw new ImageRejectedException("仅支持 JPG、PNG 与 WebP");
                }

                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (Math.min(width, height) < MIN_SIDE) {
                    throw new ImageRejectedException("图片过小，最短边需不小于 " + MIN_SIDE + " 像素");
                }
                if ((long) width * height > maxPixels) {
                    throw new ImageRejectedException("图片像素总量过大");
                }

                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw new ImageRejectedException("文件已损坏或不是受支持的图片");
                }

                return new ImageMeta(
                        format,
                        CONTENT_TYPES.get(format),
                        EXTENSIONS.get(format),
                        width,
                        height,
                        data.length,
                        image.getColorModel().hasAlpha());
            } finally {
                reader.dispose();
            }
        } catch (ImageRejectedException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new ImageRejectedException("文件已损坏或不是受支持的图片");
        }
    }
}
