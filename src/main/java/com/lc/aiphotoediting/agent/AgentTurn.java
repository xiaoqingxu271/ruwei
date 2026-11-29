package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.run.RunStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 一轮自然语言指令的规划与执行进度。plan 即断点，刷新后按已落库的步骤状态展示。
 */
@Entity
@Table(name = "agent_runs")
public class AgentTurn {

    @Id
    @Column(columnDefinition = "char(36)")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "char(36)")
    private UUID userId;

    @Column(name = "session_id", nullable = false, columnDefinition = "char(36)")
    private UUID sessionId;

    @Column(nullable = false)
    private int revision;

    @Column(nullable = false, columnDefinition = "text")
    private String goal;

    @Column(nullable = false, columnDefinition = "text")
    private String reply;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "json")
    private List<Map<String, Object>> plan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RunStatus status;

    @Column(columnDefinition = "text")
    private String error;

    /**
     * 并发确认/重试同一轮时，只有第一个请求能占用；后到者得到乐观锁冲突。
     */
    @Version
    @Column(nullable = false)
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AgentTurn() {
    }

    public AgentTurn(UUID id, UUID userId, UUID sessionId, int revision, String goal,
                     String reply, List<Map<String, Object>> plan, RunStatus status,
                     String error) {
        this.id = id;
        this.userId = userId;
        this.sessionId = sessionId;
        this.revision = revision;
        this.goal = goal;
        this.reply = reply;
        this.plan = plan;
        this.status = status;
        this.error = error;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public int getRevision() {
        return revision;
    }

    public String getGoal() {
        return goal;
    }

    public String getReply() {
        return reply;
    }

    public void setReply(String reply) {
        this.reply = reply;
    }

    public List<Map<String, Object>> getPlan() {
        return plan;
    }

    public void setPlan(List<Map<String, Object>> plan) {
        if (plan == null) {
            this.plan = List.of();
            return;
        }
        List<Map<String, Object>> copy = new java.util.ArrayList<>(plan.size());
        for (Map<String, Object> step : plan) {
            copy.add(new LinkedHashMap<>(step));
        }
        this.plan = List.copyOf(copy);
    }

    public RunStatus getStatus() {
        return status;
    }

    public void setStatus(RunStatus status) {
        this.status = status;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
