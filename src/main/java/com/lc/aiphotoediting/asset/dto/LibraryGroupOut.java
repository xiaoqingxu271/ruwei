package com.lc.aiphotoediting.asset.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record LibraryGroupOut(
        UUID sessionId,
        String title,
        Instant updatedAt,
        AssetOut cover,
        List<AssetOut> assets
) {
}
