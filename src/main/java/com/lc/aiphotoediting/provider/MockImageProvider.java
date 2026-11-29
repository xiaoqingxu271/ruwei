package com.lc.aiphotoediting.provider;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 本地占位图实现，不产生真实调用费用。构图由提示词哈希决定，同一提示词结果稳定。
 */
public class MockImageProvider implements ImageProvider {

    private static final int VARIANT_OFFSET = 977;

    private final Duration stepDelay;

    public MockImageProvider(Duration stepDelay) {
        this.stepDelay = stepDelay == null ? Duration.ZERO : stepDelay;
    }

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public List<byte[]> generate(GenerateRequest request, ProgressCallback onProgress) {
        ProgressCallback progress = ProgressCallback.orNone(onProgress);
        long seed = seedOf(request.prompt());
        List<byte[]> images = new ArrayList<>(request.count());

        for (int index = 0; index < request.count(); index++) {
            pause();
            progress.report(percent(index, request.count()), "生成第 " + (index + 1) + " / " + request.count() + " 张");
            images.add(render(request, seed + (long) index * VARIANT_OFFSET, index));
        }

        return images;
    }

    @Override
    public List<byte[]> edit(EditRequest request, ProgressCallback onProgress) {
        ProgressCallback progress = ProgressCallback.orNone(onProgress);
        BufferedImage source = decode(request.image());
        int width = request.width() != null ? request.width() : source.getWidth();
        int height = request.height() != null ? request.height() : source.getHeight();
        long seed = seedOf(request.prompt());
        List<byte[]> images = new ArrayList<>(request.count());

        for (int index = 0; index < request.count(); index++) {
            pause();
            progress.report(percent(index, request.count()), "生成第 " + (index + 1) + " / " + request.count() + " 张");
            images.add(compose(source, width, height, seed + (long) index * VARIANT_OFFSET, request.prompt()));
        }

        return images;
    }

    @Override
    public byte[] upscale(byte[] image, int scale, ProgressCallback onProgress) {
        if (scale < 1 || scale > 8) {
            throw new IllegalArgumentException("放大倍数需在 1–8 之间");
        }
        ProgressCallback progress = ProgressCallback.orNone(onProgress);
        BufferedImage source = decode(image);

        progress.report(40, "放大画幅");
        pause();

        int width = source.getWidth() * scale;
        int height = source.getHeight() * scale;
        if (!ImageOps.upscaleFits(source.getWidth(), source.getHeight(), scale)) {
            throw new ProviderException("放大后像素总量过大");
        }

        BufferedImage enlarged = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = graphics(enlarged);
        try {
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }

        progress.report(90, "保存结果");
        return png(enlarged);
    }

    private byte[] render(GenerateRequest request, long seed, int index) {
        int width = request.width();
        int height = request.height();
        double hue = hueOf(seed);

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = graphics(image);
        try {
            graphics.setColor(hsl(hue, 0.38, 0.82));
            graphics.fillRect(0, 0, width, height);

            int shortSide = Math.min(width, height);
            int radius = shortSide / 3 + (index % 3) * shortSide / 24;
            graphics.setColor(hsl(hue + 0.5, 0.5, 0.45));
            graphics.fillOval(
                    width / 2 - radius, height / 2 - radius, radius * 2, radius * 2);

            drawLabel(graphics, width, height, request.prompt(), index + 1);
        } finally {
            graphics.dispose();
        }
        return png(image);
    }

    private byte[] compose(BufferedImage source, int width, int height, long seed, String prompt) {
        double hue = hueOf(seed);
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = graphics(canvas);
        try {
            graphics.setColor(hsl(hue, 0.38, 0.82));
            graphics.fillRect(0, 0, width, height);

            // 同尺寸当作换背景，略缩小主体露出新底；扩图则原大居中
            double factor = (width == source.getWidth() && height == source.getHeight()) ? 0.88 : 1.0;
            int subjectWidth = Math.max(1, (int) Math.round(source.getWidth() * factor));
            int subjectHeight = Math.max(1, (int) Math.round(source.getHeight() * factor));
            graphics.drawImage(
                    source,
                    (width - subjectWidth) / 2,
                    (height - subjectHeight) / 2,
                    subjectWidth,
                    subjectHeight,
                    null);

            drawLabel(graphics, width, height, prompt, null);
        } finally {
            graphics.dispose();
        }
        return png(canvas);
    }

    private static void drawLabel(Graphics2D graphics, int width, int height,
                                  String prompt, Integer index) {
        int size = Math.max(14, Math.min(28, Math.min(width, height) / 40));
        graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, size));
        graphics.setColor(Color.WHITE);

        FontMetrics metrics = graphics.getFontMetrics();
        int limit = Math.max(1, Math.min(40, (width - 32) / Math.max(1, size)));
        int x = 16;
        int y = 16 + metrics.getAscent();
        graphics.drawString(clip(prompt, limit), x, y);

        if (index != null) {
            y += metrics.getHeight();
            graphics.drawString("#" + index, x, y);
        }
    }

    private static BufferedImage decode(byte[] data) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
            if (image == null) {
                throw new ProviderException("无法读取原始图片");
            }
            return image;
        } catch (IOException exception) {
            throw new ProviderException("无法读取原始图片", exception);
        }
    }

    private static byte[] png(BufferedImage image) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", output)) {
                throw new ProviderException("PNG 编码失败");
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new ProviderException("PNG 编码失败", exception);
        }
    }

    private void pause() {
        if (stepDelay.isZero() || stepDelay.isNegative()) {
            return;
        }
        try {
            Thread.sleep(stepDelay);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ProviderException("生成被中断", exception);
        }
    }

    private static int percent(int index, int count) {
        return (int) Math.round((index + 1) * 100.0 / count);
    }

    private static double hueOf(long seed) {
        return Math.floorMod(seed, 360L) / 360.0;
    }

    private static long seedOf(String prompt) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(prompt.getBytes(StandardCharsets.UTF_8));
            return ((digest[0] & 0xffL) << 24)
                    | ((digest[1] & 0xffL) << 16)
                    | ((digest[2] & 0xffL) << 8)
                    | (digest[3] & 0xffL);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private static String clip(String text, int maxCodePoints) {
        String flat = text.strip().replaceAll("\\s+", " ");
        StringBuilder builder = new StringBuilder();
        flat.codePoints().limit(maxCodePoints).forEach(builder::appendCodePoint);
        return builder.toString();
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        return graphics;
    }

    private static Color hsl(double hue, double saturation, double lightness) {
        double h = hue - Math.floor(hue);
        double q = lightness < 0.5
                ? lightness * (1 + saturation)
                : lightness + saturation - lightness * saturation;
        double p = 2 * lightness - q;
        return new Color(
                channel(hueToRgb(p, q, h + 1.0 / 3)),
                channel(hueToRgb(p, q, h)),
                channel(hueToRgb(p, q, h - 1.0 / 3)));
    }

    private static double hueToRgb(double p, double q, double t) {
        double value = t;
        if (value < 0) {
            value += 1;
        }
        if (value > 1) {
            value -= 1;
        }
        if (value < 1.0 / 6) {
            return p + (q - p) * 6 * value;
        }
        if (value < 0.5) {
            return q;
        }
        if (value < 2.0 / 3) {
            return p + (q - p) * (2.0 / 3 - value) * 6;
        }
        return p;
    }

    private static int channel(double value) {
        return (int) Math.round(Math.max(0, Math.min(1, value)) * 255);
    }
}
