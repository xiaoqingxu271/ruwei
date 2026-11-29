package com.lc.aiphotoediting.run;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * 单次工具调用的执行记录。run id 同时作为队列任务 ID，重复投递不会重复执行。
 * 状态流转集中在这里，Service 只负责持久化与推送。
 */
@Entity
@Table(name = "tool_runs")
public class ToolRun {

    @Id
    @UuidGenerator
    @Column(columnDefinition = "char(36)")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "char(36)")
    private UUID userId;

    /**
     * 从创作页直接发起生成时还没有会话，产出图片届时不进任何图片墙。
     */
    @Column(name = "session_id", columnDefinition = "char(36)")
    private UUID sessionId;

    @Column(nullable = false, length = 48)
    private String tool;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RunStatus status;

    @Column(nullable = false)
    private int progress;

    @Column(nullable = false, length = 64)
    private String stage;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "json")
    private Map<String, Object> params;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "json")
    private Map<String, Object> result;

    @Column(columnDefinition = "text")
    private String error;

    @Column(nullable = false)
    private int retries;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ToolRun() {
    }

    public ToolRun(UUID userId, UUID sessionId, String tool, Map<String, Object> params) {
        this.userId = userId;
        this.sessionId = sessionId;
        this.tool = tool;
        this.params = params == null ? Map.of() : Map.copyOf(params);
        this.result = Map.of();
        this.status = RunStatus.queued;
        this.progress = 0;
        this.stage = "等待开始";
    }

    public void start(Instant now) {
        require(RunStatus.queued, "开始");
        status = RunStatus.running;
        startedAt = now;
        progress = 5;
        stage = "已开始";
    }

    /**
     * 进度只增不减，避免乱序回调把进度条往回拉。
     */
    public void report(int percent, String stage, Map<String, Object> result) {
        require(RunStatus.running, "上报进度");
        progress = Math.max(progress, Math.max(0, Math.min(100, percent)));
        if (stage != null && !stage.isBlank()) {
            this.stage = stage;
        }
        if (result != null) {
            this.result = Map.copyOf(result);
        }
    }

    public void succeed(Map<String, Object> result, Instant now) {
        require(RunStatus.running, "完成");
        status = RunStatus.succeeded;
        progress = 100;
        stage = "已完成";
        error = null;
        this.result = result == null ? Map.of() : Map.copyOf(result);
        finishedAt = now;
    }

    public void fail(String error, Instant now) {
        require(RunStatus.running, "失败");
        if (error == null || error.isBlank()) {
            throw new IllegalArgumentException("失败原因不能为空");
        }
        status = RunStatus.failed;
        stage = "已结束";
        this.error = error;
        result = Map.of();
        finishedAt = now;
    }

    public void cancel(Instant now) {
        if (status != RunStatus.queued && status != RunStatus.running) {
            throw new IllegalStateException("任务状态 " + status + " 不能取消");
        }
        status = RunStatus.canceled;
        stage = "已结束";
        finishedAt = now;
    }

    /**
     * 崩溃恢复：把长时间停在 running 的任务放回队列。超过次数上限直接失败，
     * 避免反复重启的任务无限占用 worker。
     */
    public void recover(Instant now, int maxRecoveries) {
        require(RunStatus.running, "恢复");
        if (retries >= maxRecoveries) {
            fail("任务多次中断，请重试", now);
            return;
        }
        retries++;
        status = RunStatus.queued;
        progress = 0;
        stage = "等待恢复";
        startedAt = null;
        finishedAt = null;
        error = null;
    }

    private void require(RunStatus expected, String action) {
        if (status != expected) {
            throw new IllegalStateException("任务状态 " + status + " 不能" + action);
        }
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

    public String getTool() {
        return tool;
    }

    public RunStatus getStatus() {
        return status;
    }

    public int getProgress() {
        return progress;
    }

    public String getStage() {
        return stage;
    }

    public Map<String, Object> getParams() {
        return params;
    }

    public Map<String, Object> getResult() {
        return result;
    }

    public String getError() {
        return error;
    }

    public int getRetries() {
        return retries;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
