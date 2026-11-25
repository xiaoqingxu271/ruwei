package com.lc.aiphotoediting.session;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EditSessionRepository extends JpaRepository<EditSession, UUID> {

    List<EditSession> findByUserIdOrderByUpdatedAtDesc(UUID userId);

    Optional<EditSession> findByIdAndUserId(UUID id, UUID userId);
}
