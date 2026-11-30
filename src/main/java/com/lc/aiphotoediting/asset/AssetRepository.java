package com.lc.aiphotoediting.asset;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssetRepository extends JpaRepository<Asset, UUID> {

    List<Asset> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    List<Asset> findByUserIdAndKindNotInOrderByCreatedAtDesc(
            UUID userId, Collection<AssetKind> kinds, Pageable pageable);

    Optional<Asset> findByIdAndUserId(UUID id, UUID userId);

    List<Asset> findByIdInAndUserId(Collection<UUID> ids, UUID userId);
}
