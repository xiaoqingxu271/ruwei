package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.canvas.CanvasRenderer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.selection.MaskOps;
import com.lc.aiphotoediting.session.SelectionStore.StoredSelection;
import com.lc.aiphotoediting.session.dto.MarkerOut;
import com.lc.aiphotoediting.session.dto.SelectionIn;
import com.lc.aiphotoediting.session.dto.SelectionOut;
import com.lc.aiphotoediting.storage.StorageService;
import com.lc.aiphotoediting.tool.ToolException;
import org.springframework.stereotype.Service;

import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 选区生命周期：点选/笔刷生成遮罩、按 revision 存取、为工具与 Agent 提供遮罩。
 * SAM 尚未接入时点选走「魔法棒 + 圆圈」兜底，接口保持不变。
 */
@Service
public class SelectionService {

    private static final double DEFAULT_RADIUS = 0.03;
    private static final int MAX_POINTS = 32;
    private static final int MAX_STROKES = 32;
    private static final int MAX_STROKE_POINTS = 20_000;

    private final SessionService sessions;
    private final AssetService assets;
    private final StorageService storage;
    private final CanvasRenderer renderer;
    private final SelectionStore store;

    public SelectionService(SessionService sessions, AssetService assets,
                            StorageService storage, CanvasRenderer renderer,
                            SelectionStore store) {
        this.sessions = sessions;
        this.assets = assets;
        this.storage = storage;
        this.renderer = renderer;
        this.store = store;
    }

    public SelectionOut select(UUID userId, UUID sessionId, SelectionIn input) {
        EditSession session = sessions.requireSession(sessionId, userId);
        int revision = session.getRevision();
        if (input.revision() == null || input.revision() != revision) {
            throw new StaleSelectionException();
        }

        List<SelectionIn.PointIn> points = input.points() == null ? List.of() : input.points();
        List<List<SelectionIn.PointIn>> strokes =
                input.strokes() == null ? List.of() : input.strokes();
        if (points.isEmpty() && strokes.isEmpty()) {
            throw new EmptySelectionException("请点选或涂抹选区");
        }
        if (points.size() > MAX_POINTS) {
            throw new EmptySelectionException("一次最多点选 " + MAX_POINTS + " 个位置");
        }
        if (strokes.size() > MAX_STROKES) {
            throw new EmptySelectionException("一次最多 " + MAX_STROKES + " 笔");
        }

        LayerDocument document = sessions.document(userId, sessionId);
        StoredSelection previous = currentStored(sessionId, revision);
        boolean usePoints = !points.isEmpty();
        StoredSelection base = usePoints
                ? (input.append() ? previous : null)
                : previous;

        BufferedImage mask;
        List<MarkerOut> markers;
        if (usePoints) {
            List<Point2D.Double> selected = validatePoints(points);
            mask = MaskOps.selectPoints(renderer.render(userId, document), selected);
            markers = base == null ? new ArrayList<>() : new ArrayList<>(base.markers());
            int next = markers.size() + 1;
            for (SelectionIn.PointIn point : points) {
                markers.add(new MarkerOut(next++, point.x(), point.y()));
            }
            BufferedImage baseMask = base == null ? null : maskOf(userId, base);
            if (baseMask != null) {
                mask = MaskOps.union(baseMask, mask);
            }
        } else {
            List<List<Point2D.Double>> cleanStrokes = validateStrokes(strokes);
            BufferedImage baseMask = base == null ? null : maskOf(userId, base);
            double radius = radiusOf(input.radius());
            mask = MaskOps.selectStrokes(
                    document.width(), document.height(), cleanStrokes, radius, baseMask);
            markers = base == null ? new ArrayList<>() : new ArrayList<>(base.markers());
        }

        if (MaskOps.isEmpty(mask)) {
            throw new EmptySelectionException("选区为空，请重新选择");
        }

        Asset asset = assets.createFromBytes(
                userId, MaskOps.overlayPng(mask), AssetKind.mask, AssetSource.tool);
        StoredSelection stored = new StoredSelection(revision, asset.getId(), markers);
        store.save(sessionId, stored);
        return new SelectionOut(revision, AssetOut.from(asset, storage), markers);
    }

    public SelectionOut current(UUID userId, UUID sessionId) {
        EditSession session = sessions.requireSession(sessionId, userId);
        StoredSelection stored = currentStored(sessionId, session.getRevision());
        if (stored == null) {
            return null;
        }
        return assets.findForUser(stored.maskAssetId(), userId)
                .map(asset -> new SelectionOut(
                        stored.revision(), AssetOut.from(asset, storage), stored.markers()))
                .orElse(null);
    }

    /**
     * 目前没有需要预热的 embedding；保留接口让前端逻辑与 SAM 版本一致。
     */
    public void prepare(UUID userId, UUID sessionId) {
        sessions.requireSession(sessionId, userId);
    }

    public void clear(UUID userId, UUID sessionId) {
        sessions.requireSession(sessionId, userId);
        store.clear(sessionId);
    }

    /**
     * Agent 规划时把当前选区钉进步骤，后续步骤共享同一张遮罩。
     */
    public UUID pinnedMask(UUID userId, UUID sessionId, int revision) {
        sessions.requireSession(sessionId, userId);
        StoredSelection stored = currentStored(sessionId, revision);
        return stored == null ? null : stored.maskAssetId();
    }

    /**
     * 工具取遮罩：显式 mask_asset_id 优先，不要求 revision 仍等于当前值；
     * 没有显式 id 时只认当前 revision 的选区，没有选区返回 null（改整层）。
     */
    public byte[] maskForTool(ToolRun run, LayerDocument document) {
        Map<String, Object> params = run.getParams();
        int currentRevision = sessions.revision(run.getUserId(), run.getSessionId());
        Object requested = params.get("revision");
        if (requested != null) {
            int revision = requested instanceof Number number ? number.intValue() : -1;
            if (revision != currentRevision) {
                throw new ToolException("选区已过期，请重新选择");
            }
        }

        UUID explicit = maskId(params.get("mask_asset_id"));
        if (explicit != null) {
            return readMask(explicit, run.getUserId(), document);
        }
        StoredSelection stored = currentStored(run.getSessionId(), currentRevision);
        if (stored == null) {
            return null;
        }
        return readMask(stored.maskAssetId(), run.getUserId(), document);
    }

    private byte[] readMask(UUID maskId, UUID userId, LayerDocument document) {
        Asset asset = assets.findForUser(maskId, userId)
                .orElseThrow(() -> new ToolException("选区不存在，请重新选择"));
        if (asset.getKind() != AssetKind.mask) {
            throw new ToolException("选区不存在，请重新选择");
        }
        if (asset.getWidth() != document.width() || asset.getHeight() != document.height()) {
            throw new ToolException("画幅已变，选区失效，请重新选择");
        }
        try (InputStream input = storage.get(asset.getStorageKey())) {
            return input.readAllBytes();
        } catch (IOException exception) {
            throw new ToolException("选区读取失败，请重新选择", exception);
        }
    }

    private BufferedImage maskOf(UUID userId, StoredSelection stored) {
        Asset asset = assets.findForUser(stored.maskAssetId(), userId).orElse(null);
        if (asset == null) {
            return null;
        }
        try (InputStream input = storage.get(asset.getStorageKey())) {
            return MaskOps.fromOverlay(input.readAllBytes());
        } catch (IOException exception) {
            throw new SelectionUnavailableException("选区读取失败，请重新选择", exception);
        }
    }

    private StoredSelection currentStored(UUID sessionId, int revision) {
        return store.get(sessionId)
                .filter(stored -> stored.revision() == revision)
                .orElse(null);
    }

    private static List<Point2D.Double> validatePoints(List<SelectionIn.PointIn> points) {
        List<Point2D.Double> selected = new ArrayList<>(points.size());
        for (SelectionIn.PointIn point : points) {
            selected.add(validatePoint(point));
        }
        return selected;
    }

    private static List<List<Point2D.Double>> validateStrokes(
            List<List<SelectionIn.PointIn>> strokes) {
        List<List<Point2D.Double>> clean = new ArrayList<>();
        int total = 0;
        for (List<SelectionIn.PointIn> stroke : strokes) {
            if (stroke == null || stroke.isEmpty()) {
                continue;
            }
            total += stroke.size();
            if (total > MAX_STROKE_POINTS) {
                throw new EmptySelectionException("选区笔画过多，请分批选择");
            }
            List<Point2D.Double> points = new ArrayList<>(stroke.size());
            for (SelectionIn.PointIn point : stroke) {
                points.add(validatePoint(point));
            }
            clean.add(points);
        }
        if (clean.isEmpty()) {
            throw new EmptySelectionException("请点选或涂抹选区");
        }
        return clean;
    }

    private static Point2D.Double validatePoint(SelectionIn.PointIn point) {
        if (point == null || point.x() == null || point.y() == null
                || !Double.isFinite(point.x()) || !Double.isFinite(point.y())) {
            throw new EmptySelectionException("选区坐标不合法");
        }
        if (point.x() < 0 || point.x() > 1 || point.y() < 0 || point.y() > 1) {
            throw new EmptySelectionException("选区坐标超出画布范围");
        }
        return new Point2D.Double(point.x(), point.y());
    }

    private static double radiusOf(Double input) {
        if (input == null) {
            return DEFAULT_RADIUS;
        }
        if (!Double.isFinite(input) || input <= 0 || input > 0.5) {
            throw new EmptySelectionException("笔刷粗细不合法");
        }
        return input;
    }

    private static UUID maskId(Object raw) {
        if (raw == null || raw.toString().isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.toString());
        } catch (IllegalArgumentException exception) {
            throw new ToolException("选区参数不合法，请重新选择");
        }
    }
}
