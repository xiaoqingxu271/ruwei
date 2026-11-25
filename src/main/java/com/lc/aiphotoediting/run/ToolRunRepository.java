package com.lc.aiphotoediting.run;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ToolRunRepository extends JpaRepository<ToolRun, UUID> {

    Optional<ToolRun> findByIdAndUserId(UUID id, UUID userId);

    List<ToolRun> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
}
