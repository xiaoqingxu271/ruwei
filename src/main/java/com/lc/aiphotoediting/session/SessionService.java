package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetNotFoundException;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.canvas.DocumentFactory;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.session.dto.HistoryOut;
import com.lc.aiphotoediting.session.dto.SessionCreateIn;
import com.lc.aiphotoediting.session.dto.SessionDetailOut;
import com.lc.aiphotoediting.session.dto.SessionOut;
import com.lc.aiphotoediting.session.dto.SessionPatchIn;
import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class SessionService {

    private static final String DEFAULT_TITLE = "未命名会话";
    private static final int HISTORY_LIMIT = 20;

    private final EditSessionRepository sessions;
    private final SessionAssetRepository sessionAssets;
    private final EditHistoryRepository histories;
    private final AssetService assets;
    private final StorageService storage;
    private final ObjectMapper objectMapper;

    public SessionService(EditSessionRepository sessions, SessionAssetRepository sessionAssets,
                          EditHistoryRepository histories, AssetService assets,
                          StorageService storage, ObjectMapper objectMapper) {
        this.sessions = sessions;
        this.sessionAssets = sessionAssets;
        this.histories = histories;
        this.assets = assets;
        this.storage = storage;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public SessionDetailOut create(UUID userId, SessionCreateIn input) {
        Asset current = requireAsset(input.currentAssetId(), userId);

        List<Asset> wall = new ArrayList<>();
        wall.add(current);
        LinkedHashSet<UUID> seen = new LinkedHashSet<>();
        seen.add(current.getId());
        for (UUID assetId : input.assetIds()) {
            if (!seen.add(assetId)) {
                continue;
            }
            wall.add(requireAsset(assetId, userId));
        }

        LayerDocument document = DocumentFactory.of(current);
        EditSession session = sessions.save(new EditSession(
                UUID.randomUUID(),
                userId,
                input.title() == null ? DEFAULT_TITLE : input.title(),
                current.getId(),
                current.getId(),
                1,
                1,
                toJson(document)));

        for (int position = 0; position < wall.size(); position++) {
            sessionAssets.save(new SessionAsset(
                    UUID.randomUUID(), session.getId(), wall.get(position).getId(), position));
        }

        Map<String, Object> result = new LinkedHashMap<>(snapshot(session));
        result.put("asset_id", current.getId().toString());
        histories.save(new EditHistory(
                UUID.randomUUID(), session.getId(), 1, "create_session", Map.of(), result));

        return detail(session);
    }

    @Transactional(readOnly = true)
    public List<SessionOut> list(UUID userId) {
        return sessions.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(SessionOut::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public SessionDetailOut detail(UUID userId, UUID sessionId) {
        return detail(requireSession(sessionId, userId));
    }

    @Transactional(readOnly = true)
    public LayerDocument document(UUID userId, UUID sessionId) {
        return toDocument(requireSession(sessionId, userId));
    }

    @Transactional
    public SessionDetailOut applyToolDocument(UUID userId, UUID sessionId, String action,
                                             Map<String, Object> params, LayerDocument document) {
        EditSession session = requireSession(sessionId, userId);
        applyEdit(session, action, document, session.getCurrentAssetId(), params, Map.of(), true);
        return detail(sessions.save(session));
    }

    @Transactional(readOnly = true)
    public List<HistoryOut> history(UUID userId, UUID sessionId) {
        EditSession session = requireSession(sessionId, userId);
        return histories.findBySessionIdOrderBySeqDesc(session.getId()).stream()
                .map(HistoryOut::from)
                .toList();
    }

    @Transactional
    public SessionDetailOut patch(UUID userId, UUID sessionId, SessionPatchIn input) {
        EditSession session = requireSession(sessionId, userId);
        if (input.title() != null) {
            session.setTitle(input.title());
        }
        if (input.currentAssetId() != null) {
            Asset asset = requireAsset(input.currentAssetId(), userId);
            switchCurrent(session, asset);
        }
        return detail(sessions.save(session));
    }

    @Transactional
    public SessionDetailOut undo(UUID userId, UUID sessionId) {
        EditSession session = requireSession(sessionId, userId);
        if (session.getHistorySeq() <= 1) {
            throw new CannotUndoException();
        }
        EditHistory entry = histories.findBySessionIdAndSeq(session.getId(), session.getHistorySeq())
                .orElseThrow(CannotUndoException::new);
        Map<String, Object> before = asMap(entry.getParams().get("before"));
        restore(session, before, new CannotUndoException());
        session.setHistorySeq(session.getHistorySeq() - 1);
        return detail(sessions.save(session));
    }

    @Transactional
    public SessionDetailOut redo(UUID userId, UUID sessionId) {
        EditSession session = requireSession(sessionId, userId);
        EditHistory entry = histories
                .findBySessionIdAndSeq(session.getId(), session.getHistorySeq() + 1)
                .orElseThrow(CannotRedoException::new);
        restore(session, entry.getResult(), new CannotRedoException());
        session.setHistorySeq(session.getHistorySeq() + 1);
        return detail(sessions.save(session));
    }

    private SessionDetailOut detail(EditSession session) {
        return SessionDetailOut.of(
                session,
                toDocument(session),
                previousDocument(session),
                wall(session),
                session.getHistorySeq() > 1,
                canRedo(session));
    }

    private boolean canRedo(EditSession session) {
        return histories.findFirstBySessionIdOrderBySeqDesc(session.getId())
                .map(entry -> entry.getSeq() > session.getHistorySeq())
                .orElse(false);
    }

    private LayerDocument previousDocument(EditSession session) {
        if (session.getHistorySeq() <= 1) {
            return null;
        }
        return histories.findBySessionIdAndSeq(session.getId(), session.getHistorySeq())
                .map(EditHistory::getParams)
                .map(params -> params.get("before"))
                .map(SessionService::asMap)
                .map(before -> before.get("document"))
                .map(raw -> objectMapper.convertValue(raw, LayerDocument.class))
                .orElse(null);
    }

    /**
     * 切换当前图：优先恢复该图上次在画布上的文档；画布被裁剪过或从未出现过则重建。
     */
    private void switchCurrent(EditSession session, Asset asset) {
        LayerDocument current = toDocument(session);
        if (asset.getId().equals(session.getCurrentAssetId())) {
            if (!croppedBase(current, asset)) {
                return;
            }
            applyEdit(session, "switch_current", current, asset.getId(), Map.of(), Map.of(), true);
            return;
        }

        LayerDocument target = lastDocumentFor(session, asset.getId());
        if (target == null || croppedBase(target, asset)) {
            target = DocumentFactory.of(asset);
        }
        applyEdit(session, "switch_current", target, asset.getId(), Map.of(), Map.of(), true);
    }

    /**
     * 一次可撤销编辑：截断重做分支、写 before/result 快照、限制历史条数。
     */
    private void applyEdit(EditSession session, String action, LayerDocument document,
                           UUID currentAssetId, Map<String, Object> extraParams,
                           Map<String, Object> result, boolean bumpRevision) {
        Map<String, Object> before = snapshot(session);
        Map<String, Object> nextDocument = toJson(document);
        boolean currentChanged = !currentAssetId.equals(session.getCurrentAssetId());
        if (!currentChanged && nextDocument.equals(session.getDocument())) {
            return;
        }
        int nextRevision = bumpRevision ? session.getRevision() + 1 : session.getRevision();

        histories.deleteBySessionIdAndSeqGreaterThan(session.getId(), session.getHistorySeq());
        histories.flush();

        session.applyState(nextDocument, currentAssetId, nextRevision);
        int seq = session.getHistorySeq() + 1;

        Map<String, Object> params = new LinkedHashMap<>(extraParams);
        params.put("before", before);
        Map<String, Object> storedResult = new LinkedHashMap<>(result);
        storedResult.put("document", nextDocument);
        storedResult.put("current_asset_id", currentAssetId.toString());
        storedResult.put("revision", nextRevision);

        histories.save(new EditHistory(
                UUID.randomUUID(), session.getId(), seq, action, params, storedResult));
        histories.deleteBySessionIdAndSeqLessThanEqual(session.getId(), seq - HISTORY_LIMIT);
        session.setHistorySeq(seq);
    }

    private Map<String, Object> snapshot(EditSession session) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("document", session.getDocument());
        state.put("current_asset_id", session.getCurrentAssetId().toString());
        state.put("revision", session.getRevision());
        return state;
    }

    private void restore(EditSession session, Map<String, Object> state, RuntimeException failure) {
        Object document = state.get("document");
        Object current = state.get("current_asset_id");
        Object revision = state.get("revision");
        if (document == null || current == null || !(revision instanceof Number number)) {
            throw failure;
        }
        session.applyState(
                asMap(document),
                UUID.fromString(current.toString()),
                number.intValue());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object raw) {
        return raw instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private LayerDocument lastDocumentFor(EditSession session, UUID assetId) {
        for (EditHistory entry : histories.findBySessionIdOrderBySeqDesc(session.getId())) {
            LayerDocument found = documentFor(entry.getResult(), assetId);
            if (found == null) {
                found = documentFor(asMap(entry.getParams().get("before")), assetId);
            }
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private LayerDocument documentFor(Map<String, Object> state, UUID assetId) {
        if (state == null || !assetId.toString().equals(String.valueOf(state.get("current_asset_id")))) {
            return null;
        }
        Object document = state.get("document");
        return document == null ? null : objectMapper.convertValue(document, LayerDocument.class);
    }

    private static boolean croppedBase(LayerDocument document, Asset asset) {
        if (document.layers().size() != 1) {
            return false;
        }
        Layer layer = document.layers().get(0);
        if (layer.assetId() == null || !layer.assetId().equals(asset.getId())) {
            return false;
        }
        return document.width() < asset.getWidth() || document.height() < asset.getHeight();
    }

    private List<AssetOut> wall(EditSession session) {
        return sessionAssets.findBySessionIdOrderByPositionAsc(session.getId()).stream()
                .map(item -> assets.findForUser(item.getAssetId(), session.getUserId()))
                .flatMap(java.util.Optional::stream)
                .map(asset -> AssetOut.from(asset, storage))
                .toList();
    }

    @Transactional(readOnly = true)
    List<Asset> wallAssets(UUID userId, UUID sessionId) {
        EditSession session = requireSession(sessionId, userId);
        return sessionAssets.findBySessionIdOrderByPositionAsc(session.getId()).stream()
                .map(item -> assets.findForUser(item.getAssetId(), userId))
                .flatMap(java.util.Optional::stream)
                .toList();
    }

    EditSession requireSession(UUID sessionId, UUID userId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .orElseThrow(SessionNotFoundException::new);
    }

    private Asset requireAsset(UUID assetId, UUID userId) {
        return assets.findForUser(assetId, userId)
                .orElseThrow(() -> new AssetNotFoundException("图片不存在"));
    }

    private Map<String, Object> toJson(LayerDocument document) {
        return objectMapper.convertValue(document, new TypeReference<Map<String, Object>>() {
        });
    }

    private LayerDocument toDocument(EditSession session) {
        return objectMapper.convertValue(session.getDocument(), LayerDocument.class);
    }
}
