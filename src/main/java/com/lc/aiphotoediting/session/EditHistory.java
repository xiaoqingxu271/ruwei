package com.lc.aiphotoediting.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * 可撤销操作的快照：before 用于撤销，result 用于重做。
 */
@Entity
@Table(name = "edit_history")
public class EditHistory {

    @Id
    @Column(columnDefinition = "char(36)")
    private UUID id;

    @Column(name = "session_id", nullable = false, columnDefinition = "char(36)")
    private UUID sessionId;

    @Column(nullable = false)
    private int seq;

    @Column(nullable = false, length = 48)
    private String action;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "json")
    private Map<String, Object> params;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "json")
    private Map<String, Object> result;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected EditHistory() {
    }

    public EditHistory(UUID id, UUID sessionId, int seq, String action,
                       Map<String, Object> params, Map<String, Object> result) {
        this.id = id;
        this.sessionId = sessionId;
        this.seq = seq;
        this.action = action;
        this.params = params;
        this.result = result;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public int getSeq() {
        return seq;
    }

    public String getAction() {
        return action;
    }

    public Map<String, Object> getParams() {
        return params;
    }

    public Map<String, Object> getResult() {
        return result;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
