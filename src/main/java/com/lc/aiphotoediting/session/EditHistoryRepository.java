package com.lc.aiphotoediting.session;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EditHistoryRepository extends JpaRepository<EditHistory, UUID> {

    List<EditHistory> findBySessionIdOrderBySeqDesc(UUID sessionId);
}
