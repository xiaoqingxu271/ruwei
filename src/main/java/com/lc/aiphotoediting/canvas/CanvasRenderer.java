package com.lc.aiphotoediting.canvas;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.config.ImageWorkGuard;
import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/**
 * 把图层文档合成为一张 PNG，用于导出。图层顺序即绘制顺序，末尾在最上层。
 */
@Component
public class CanvasRenderer {

    private final AssetService assets;
    private final StorageService storage;
    private final ImageWorkGuard guard;

    public CanvasRenderer(AssetService assets, StorageService storage, ImageWorkGuard guard) {
        this.assets = assets;
        this.storage = storage;
        this.guard = guard;
    }

    public byte[] render(UUID userId, LayerDocument document) {
        return render(userId, document, null, true);
    }

    /**
     * 传入底色时先铺底再合成；AI 工具需要白底整图，导出则保留透明通道。
     */
    public byte[] render(UUID userId, LayerDocument document, Color background) {
        return render(userId, document, background, true);
    }

    /**
     * includeText 为 false 时跳过文字层：提升物体时不希望把文字烘进主体。
     */
    public byte[] render(UUID userId, LayerDocument document, Color background,
                         boolean includeText) {
        return guard.run(() -> renderNow(userId, document, background, includeText));
    }

    private byte[] renderNow(UUID userId, LayerDocument document, Color background,
                             boolean includeText) {
        BufferedImage canvas = new BufferedImage(
                Math.max(1, document.width()),
                Math.max(1, document.height()),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = canvas.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            if (background != null) {
                graphics.setColor(background);
                graphics.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
            }
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);

            for (Layer layer : document.layers()) {
                if (!Boolean.TRUE.equals(layer.visible()) || layer.opacity() <= 0) {
                    continue;
                }
                graphics.setComposite(AlphaComposite.getInstance(
                        AlphaComposite.SRC_OVER, layer.opacity().floatValue()));
                if (layer.kind() == LayerKind.image && layer.assetId() != null) {
                    drawImage(graphics, userId, layer);
                } else if (layer.kind() == LayerKind.text && includeText) {
                    drawText(graphics, layer);
                }
            }
        } finally {
            graphics.dispose();
        }
        return png(canvas);
    }

    private void drawImage(Graphics2D graphics, UUID userId, Layer layer) {
        Asset asset = assets.findForUser(layer.assetId(), userId).orElse(null);
        if (asset == null) {
            return;
        }
        byte[] data;
        try (InputStream input = storage.get(asset.getStorageKey())) {
            data = input.readAllBytes();
        } catch (IOException exception) {
            return;
        }
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(data));
        } catch (IOException exception) {
            return;
        }
        if (image == null) {
            return;
        }

        AffineTransform at = placement(layer);
        at.scale((double) layer.width() / image.getWidth(),
                (double) layer.height() / image.getHeight());
        graphics.drawImage(image, at, null);
    }

    private void drawText(Graphics2D graphics, Layer layer) {
        String text = layer.text() == null ? layer.name() : layer.text();
        if (text == null || text.isBlank()) {
            return;
        }
        int fontSize = layer.fontSize() == null
                ? Math.max(12, (int) Math.round(layer.height() * 0.72))
                : layer.fontSize();
        graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, fontSize));
        graphics.setColor(parseColor(layer.fill()));
        AffineTransform previous = graphics.getTransform();
        try {
            graphics.setTransform(placement(layer));
            FontMetrics metrics = graphics.getFontMetrics();
            double x = (layer.width() - metrics.stringWidth(text)) / 2.0;
            double y = (layer.height() - metrics.getHeight()) / 2.0 + metrics.getAscent();
            graphics.drawString(text, (float) x, (float) y);
        } finally {
            graphics.setTransform(previous);
        }
    }

    /**
     * 把图层自然坐标系映射到画布：中心点、旋转、缩放，再以左上角对齐。
     */
    private static AffineTransform placement(Layer layer) {
        Transform transform = layer.transform();
        double centerX = transform.x() + layer.width() / 2.0;
        double centerY = transform.y() + layer.height() / 2.0;

        AffineTransform at = new AffineTransform();
        at.translate(centerX, centerY);
        at.rotate(Math.toRadians(transform.rotation()));
        at.scale(transform.scaleX(), transform.scaleY());
        at.translate(-layer.width() / 2.0, -layer.height() / 2.0);
        return at;
    }

    private static Color parseColor(String value) {
        if (value == null || value.isBlank()) {
            return new Color(0x141414);
        }
        String hex = value.startsWith("#") ? value.substring(1) : value;
        try {
            if (hex.length() == 3) {
                hex = "" + hex.charAt(0) + hex.charAt(0)
                        + hex.charAt(1) + hex.charAt(1)
                        + hex.charAt(2) + hex.charAt(2);
            }
            return new Color(Integer.parseInt(hex, 16));
        } catch (NumberFormatException exception) {
            return new Color(0x141414);
        }
    }

    private static byte[] png(BufferedImage image) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new CanvasToolException("画布导出失败");
        }
    }
}
