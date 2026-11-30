package com.lc.aiphotoediting.batch;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 批量任务中的一张图。任务主体复用 {@code tool_runs}，这里只保存逐项进度与产物，
 * 列表与详情由 run + items 组合返回，避免两份任务状态。
 */
@Entity
@Table(name = "batch_items")
public class BatchItem {

    @Id
    @UuidGenerator
    @Column(columnDefinition = "char(36)")
    private UUID id;

    @Column(name = "run_id", nullable = false, columnDefinition = "char(36)")
    private UUID runId;

    @Column(name = "asset_id", nullable = false, columnDefinition = "char(36)")
    private UUID assetId;

    @Column(nullable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BatchItemStatus status;

    @Column(columnDefinition = "text")
    private String error;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "json")
    private List<Map<String, Object>> outputs;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected BatchItem() {
    }

    public BatchItem(UUID runId, UUID assetId, int position) {
        this.runId = runId;
        this.assetId = assetId;
        this.position = position;
        this.status = BatchItemStatus.pending;
        this.outputs = List.of();
    }

    /** 允许 running → running：崩溃恢复后重跑同一项。succeeded 由调用方跳过。 */
    public void start(Instant now) {
        if (status != BatchItemStatus.pending && status != BatchItemStatus.running) {
            throw new IllegalStateException("批量项状态 " + status + " 不能开始");
        }
        status = BatchItemStatus.running;
        startedAt = now;
        finishedAt = null;
        error = null;
        outputs = List.of();
    }

    public void succeed(List<Map<String, Object>> outputs, Instant now) {
        if (status != BatchItemStatus.running) {
            throw new IllegalStateException("批量项状态 " + status + " 不能完成");
        }
        status = BatchItemStatus.succeeded;
        this.outputs = outputs == null ? List.of() : List.copyOf(outputs);
        error = null;
        finishedAt = now;
    }

    public void fail(String reason, Instant now) {
        if (status != BatchItemStatus.running) {
            throw new IllegalStateException("批量项状态 " + status + " 不能失败");
        }
        status = BatchItemStatus.failed;
        error = reason == null || reason.isBlank() ? "处理失败" : reason;
        finishedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getRunId() {
        return runId;
    }

    public UUID getAssetId() {
        return assetId;
    }

    public int getPosition() {
        return position;
    }

    public BatchItemStatus getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }

    public List<Map<String, Object>> getOutputs() {
        return outputs == null ? List.of() : outputs;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
