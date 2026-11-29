package com.lc.aiphotoediting.run;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ToolRunRepository extends JpaRepository<ToolRun, UUID> {

    Optional<ToolRun> findByIdAndUserId(UUID id, UUID userId);

    List<ToolRun> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    List<ToolRun> findByStatusAndCreatedAtBefore(RunStatus status, Instant cutoff, Pageable pageable);

    List<ToolRun> findByStatusAndStartedAtBefore(RunStatus status, Instant cutoff, Pageable pageable);

    long countByStatus(RunStatus status);

    long countByUserIdAndStatusIn(UUID userId, Collection<RunStatus> statuses);
}
