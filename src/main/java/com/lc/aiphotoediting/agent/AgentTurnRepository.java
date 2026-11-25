package com.lc.aiphotoediting.agent;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentTurnRepository extends JpaRepository<AgentTurn, UUID> {

    List<AgentTurn> findBySessionIdOrderByCreatedAtAsc(UUID sessionId);

    List<AgentTurn> findBySessionIdOrderByCreatedAtDesc(UUID sessionId);

    Optional<AgentTurn> findByIdAndSessionIdAndUserId(UUID id, UUID sessionId, UUID userId);
}
