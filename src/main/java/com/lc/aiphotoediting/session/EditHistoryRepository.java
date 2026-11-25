package com.lc.aiphotoediting.session;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EditHistoryRepository extends JpaRepository<EditHistory, UUID> {

    List<EditHistory> findBySessionIdOrderBySeqDesc(UUID sessionId);

    Optional<EditHistory> findBySessionIdAndSeq(UUID sessionId, int seq);

    Optional<EditHistory> findFirstBySessionIdOrderBySeqDesc(UUID sessionId);

    long deleteBySessionIdAndSeqGreaterThan(UUID sessionId, int seq);

    long deleteBySessionIdAndSeqLessThanEqual(UUID sessionId, int seq);
}
