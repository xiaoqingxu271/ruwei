package com.lc.aiphotoediting.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * 会话图片墙中的一项。position 显式写入，保证顺序稳定，不依赖插入顺序或自增。
 */
@Entity
@Table(name = "session_assets")
public class SessionAsset {

    @Id
    @Column(columnDefinition = "char(36)")
    private UUID id;

    @Column(name = "session_id", nullable = false, columnDefinition = "char(36)")
    private UUID sessionId;

    @Column(name = "asset_id", nullable = false, columnDefinition = "char(36)")
    private UUID assetId;

    @Column(nullable = false)
    private int position;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SessionAsset() {
    }

    public SessionAsset(UUID id, UUID sessionId, UUID assetId, int position) {
        this.id = id;
        this.sessionId = sessionId;
        this.assetId = assetId;
        this.position = position;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public UUID getAssetId() {
        return assetId;
    }

    public int getPosition() {
        return position;
    }
}
