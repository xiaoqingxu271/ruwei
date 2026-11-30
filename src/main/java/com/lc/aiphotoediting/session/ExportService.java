package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.common.ExportRejectedException;
import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.canvas.CanvasRenderer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.session.dto.ExportIn;
import com.lc.aiphotoediting.storage.StorageException;
import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 会话导出：当前画布合成图或会话内指定素材，连同 manifest.json 打成 zip。
 */
@Service
public class ExportService {

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    /** 画布导出前先按像素量拒绝，避免在合成阶段就分配数百 MB。 */
    private static final long MAX_CANVAS_PIXELS = 40_000_000L;

    private final SessionService sessions;
    private final CanvasRenderer renderer;
    private final StorageService storage;
    private final ObjectMapper objectMapper;
    private final long maxBytes;

    public ExportService(SessionService sessions, CanvasRenderer renderer,
                         StorageService storage, ObjectMapper objectMapper,
                         @Value("${app.export.max-bytes:67108864}") long maxBytes) {
        this.sessions = sessions;
        this.renderer = renderer;
        this.storage = storage;
        this.objectMapper = objectMapper;
        this.maxBytes = maxBytes;
    }

    @Transactional(readOnly = true)
    public PackedExport pack(UUID userId, UUID sessionId, ExportIn input) {
        EditSession session = sessions.requireSession(sessionId, userId);
        Map<UUID, Asset> wall = new LinkedHashMap<>();
        for (Asset asset : sessions.wallAssets(userId, sessionId)) {
            wall.put(asset.getId(), asset);
        }

        Map<String, byte[]> files = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        if (input.assetIds().isEmpty()) {
            LayerDocument document = sessions.document(userId, sessionId);
            if ((long) document.width() * document.height() > MAX_CANVAS_PIXELS) {
                throw new ExportRejectedException("画布过大，无法导出 PNG");
            }
            String file = "images/01-canvas.png";
            byte[] rendered = renderer.render(userId, document);
            if (rendered.length > maxBytes) {
                throw new ExportRejectedException("导出内容过大，请分批导出");
            }
            files.put(file, rendered);
            items.add(item(file, "canvas", document.width(), document.height(), null));
        } else {
            int index = 1;
            long total = 0;
            for (UUID assetId : input.assetIds()) {
                Asset asset = wall.get(assetId);
                if (asset == null) {
                    throw new ExportRejectedException("素材不在该会话中");
                }
                String file = "images/%02d-%s-%s.%s".formatted(
                        index++, asset.getKind(),
                        asset.getId().toString().substring(0, 8),
                        extension(asset));
                byte[] data = read(asset, maxBytes - total);
                total += data.length;
                files.put(file, data);
                items.add(item(file, asset.getKind().name(),
                        asset.getWidth(), asset.getHeight(), assetId));
            }
        }

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("title", session.getTitle());
        manifest.put("session_id", session.getId().toString());
        manifest.put("created_at", session.getCreatedAt().toString());
        manifest.put("items", items);
        files.put("manifest.json", objectMapper.writeValueAsBytes(manifest));

        byte[] zip = zip(files);
        return new PackedExport(zip, zipName(session.getTitle()));
    }

    private static Map<String, Object> item(String file, String kind, int width, int height,
                                            UUID assetId) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("file", file);
        item.put("kind", kind);
        item.put("ratio", ratio(width, height));
        item.put("width", width);
        item.put("height", height);
        item.put("asset_id", assetId == null ? null : assetId.toString());
        return item;
    }

    /**
     * 边读边计数，超过剩余额度立即中止；不要用 readAllBytes，否则单个超大对象
     * 就能在检查前把内存打满。
     */
    private byte[] read(Asset asset, long remaining) {
        try (InputStream input = storage.get(asset.getStorageKey())) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (out.size() + (long) read > remaining) {
                    throw new ExportRejectedException("导出内容过大，请分批导出");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (IOException exception) {
            throw new StorageException("读取素材失败", exception);
        }
    }

    private static byte[] zip(Map<String, byte[]> files) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
            zip.finish();
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("导出打包失败", exception);
        }
    }

    private static String zipName(String title) {
        String safe = title == null ? "" : title.strip()
                .replaceAll("[\\\\/:*?\"<>|\\s]+", "-")
                .replaceAll("^-+|-+$", "");
        if (safe.isEmpty()) {
            safe = "export";
        }
        if (safe.length() > 40) {
            safe = safe.substring(0, 40);
        }
        return safe + "-" + DAY.format(Instant.now()) + ".zip";
    }

    private static String extension(Asset asset) {
        return switch (asset.getImageFormat().toUpperCase(Locale.ROOT)) {
            case "JPEG", "JPG" -> "jpg";
            case "WEBP" -> "webp";
            default -> "png";
        };
    }

    private static String ratio(int width, int height) {
        int divisor = gcd(width, height);
        return (width / divisor) + ":" + (height / divisor);
    }

    private static int gcd(int a, int b) {
        return b == 0 ? Math.max(1, Math.abs(a)) : gcd(b, a % b);
    }
}
