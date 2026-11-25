package com.lc.aiphotoediting.session;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SessionAssetRepository extends JpaRepository<SessionAsset, UUID> {

    List<SessionAsset> findBySessionIdOrderByPositionAsc(UUID sessionId);

    Optional<SessionAsset> findBySessionIdAndAssetId(UUID sessionId, UUID assetId);

    long countBySessionId(UUID sessionId);
}
