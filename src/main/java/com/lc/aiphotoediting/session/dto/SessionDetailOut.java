package com.lc.aiphotoediting.session.dto;

import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.session.EditSession;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 会话详情，字段与前端 {@code SessionDetail} 一致（扁平结构）。
 */
public record SessionDetailOut(
        UUID id,
        String title,
        int revision,
        int historySeq,
        UUID originalAssetId,
        UUID currentAssetId,
        Instant createdAt,
        Instant updatedAt,
        LayerDocument document,
        LayerDocument previousDocument,
        List<AssetOut> assets,
        boolean canUndo,
        boolean canRedo
) {

    public static SessionDetailOut of(EditSession session, LayerDocument document,
                                      LayerDocument previousDocument, List<AssetOut> assets,
                                      boolean canUndo, boolean canRedo) {
        return new SessionDetailOut(
                session.getId(),
                session.getTitle(),
                session.getRevision(),
                session.getHistorySeq(),
                session.getOriginalAssetId(),
                session.getCurrentAssetId(),
                session.getCreatedAt(),
                session.getUpdatedAt(),
                document,
                previousDocument,
                assets,
                canUndo,
                canRedo);
    }
}
