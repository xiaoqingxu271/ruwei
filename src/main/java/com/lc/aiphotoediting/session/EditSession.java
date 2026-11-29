package com.lc.aiphotoediting.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "edit_sessions")
public class EditSession {

    @Id
    @Column(columnDefinition = "char(36)")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "char(36)")
    private UUID userId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "original_asset_id", nullable = false, columnDefinition = "char(36)")
    private UUID originalAssetId;

    @Column(name = "current_asset_id", nullable = false, columnDefinition = "char(36)")
    private UUID currentAssetId;

    @Column(nullable = false)
    private int revision;

    @Column(name = "history_seq", nullable = false)
    private int historySeq;

    /**
     * 持久化乐观锁；与业务字段 {@code revision} 无关。
     */
    @Version
    @Column(nullable = false)
    private long version;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "json")
    private Map<String, Object> document;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected EditSession() {
    }

    public EditSession(
            UUID id,
            UUID userId,
            String title,
            UUID originalAssetId,
            UUID currentAssetId,
            int revision,
            int historySeq,
            Map<String, Object> document
    ) {
        this.id = id;
        this.userId = userId;
        this.title = title;
        this.originalAssetId = originalAssetId;
        this.currentAssetId = currentAssetId;
        this.revision = revision;
        this.historySeq = historySeq;
        this.document = document;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public UUID getOriginalAssetId() {
        return originalAssetId;
    }

    public UUID getCurrentAssetId() {
        return currentAssetId;
    }

    public void applyState(Map<String, Object> document, UUID currentAssetId, int revision) {
        this.document = document;
        this.currentAssetId = currentAssetId;
        this.revision = revision;
    }

    public int getRevision() {
        return revision;
    }

    public int getHistorySeq() {
        return historySeq;
    }

    public void setHistorySeq(int historySeq) {
        this.historySeq = historySeq;
    }

    public Map<String, Object> getDocument() {
        return document;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
