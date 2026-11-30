package com.lc.aiphotoediting.batch;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface BatchItemRepository extends JpaRepository<BatchItem, UUID> {

    List<BatchItem> findByRunIdOrderByPositionAsc(UUID runId);

    List<BatchItem> findByRunIdInOrderByPositionAsc(Collection<UUID> runIds);
}
