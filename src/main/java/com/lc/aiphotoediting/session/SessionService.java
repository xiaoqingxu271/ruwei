package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetNotFoundException;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.canvas.DocumentFactory;
import com.lc.aiphotoediting.canvas.LayerDocument;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class SessionService {

    private static final String DEFAULT_TITLE = "未命名会话";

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

        histories.save(new EditHistory(
                UUID.randomUUID(),
                session.getId(),
                1,
                "create_session",
                Map.of(),
                Map.of("asset_ids", wall.stream().map(Asset::getId).map(UUID::toString).toList())));

        return detail(session, document, null);
    }

    @Transactional(readOnly = true)
    public List<SessionOut> list(UUID userId) {
        return sessions.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(SessionOut::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public SessionDetailOut detail(UUID userId, UUID sessionId) {
        EditSession session = requireSession(sessionId, userId);
        return detail(session, toDocument(session), null);
    }

    @Transactional
    public SessionDetailOut patch(UUID userId, UUID sessionId, SessionPatchIn input) {
        EditSession session = requireSession(sessionId, userId);
        if (input.title() != null) {
            session.setTitle(input.title());
        }
        if (input.currentAssetId() != null
                && !input.currentAssetId().equals(session.getCurrentAssetId())) {
            Asset asset = requireAsset(input.currentAssetId(), userId);
            session.switchCurrent(asset.getId(), toJson(DocumentFactory.of(asset)));
            if (sessionAssets.findBySessionIdAndAssetId(sessionId, asset.getId()).isEmpty()) {
                sessionAssets.save(new SessionAsset(
                        UUID.randomUUID(), sessionId, asset.getId(),
                        (int) sessionAssets.countBySessionId(sessionId)));
            }
        }
        return detail(session, toDocument(session), null);
    }

    private SessionDetailOut detail(EditSession session, LayerDocument document,
                                    LayerDocument previousDocument) {
        List<AssetOut> assets = wall(session);
        return SessionDetailOut.of(
                session,
                document,
                previousDocument,
                assets,
                session.getHistorySeq() > 1,
                false);
    }

    private List<AssetOut> wall(EditSession session) {
        return sessionAssets.findBySessionIdOrderByPositionAsc(session.getId()).stream()
                .map(item -> assets.findForUser(item.getAssetId(), session.getUserId()))
                .flatMap(java.util.Optional::stream)
                .map(asset -> AssetOut.from(asset, storage))
                .toList();
    }

    private EditSession requireSession(UUID sessionId, UUID userId) {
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
