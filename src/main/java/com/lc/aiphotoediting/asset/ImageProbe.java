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

    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "JPEG", "image/jpeg",
            "PNG", "image/png",
            "WEBP", "image/webp");

    private static final Map<String, String> EXTENSIONS = Map.of(
            "JPEG", "jpg",
            "PNG", "png",
            "WEBP", "webp");

    public ImageMeta probe(byte[] data) {
        if (data == null || data.length == 0) {
            throw new ImageRejectedException("文件为空");
        }
        if (data.length > MAX_FILE_BYTES) {
            throw new ImageRejectedException("文件超过 20 MB 上限");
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
                if ((long) width * height > MAX_PIXELS) {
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
