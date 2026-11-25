package com.lc.aiphotoediting.session.dto;

import com.lc.aiphotoediting.session.EditSession;

import java.time.Instant;
import java.util.UUID;

public record SessionOut(
        UUID id,
        String title,
        int revision,
        int historySeq,
        UUID originalAssetId,
        UUID currentAssetId,
        Instant createdAt,
        Instant updatedAt
) {

    public static SessionOut from(EditSession session) {
        return new SessionOut(
                session.getId(),
                session.getTitle(),
                session.getRevision(),
                session.getHistorySeq(),
                session.getOriginalAssetId(),
                session.getCurrentAssetId(),
                session.getCreatedAt(),
                session.getUpdatedAt());
    }
}
