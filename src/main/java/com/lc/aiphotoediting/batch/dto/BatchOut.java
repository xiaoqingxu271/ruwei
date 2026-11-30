package com.lc.aiphotoediting.batch.dto;

import com.lc.aiphotoediting.run.dto.RunOut;

import java.time.Instant;
import java.util.List;

/** 批量任务视图，与前端 api/batches.ts 的 Batch 契约一致。 */
public record BatchOut(
        RunOut run,
        List<BatchItemOut> items,
        Instant createdAt
) {
}
