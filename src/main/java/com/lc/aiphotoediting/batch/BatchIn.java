package com.lc.aiphotoediting.batch;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** 批量任务提交体，字段名通过全局 SNAKE_CASE 与前端 api/batches.ts 对齐。 */
public record BatchIn(
        @NotEmpty(message = "至少选择一张图片")
        @Size(max = 20, message = "一次最多处理 20 张图片")
        List<UUID> assetIds,

        @NotEmpty(message = "至少选择一步处理")
        @Size(max = 5, message = "最多选择 5 步处理")
        List<@Valid BatchOperationIn> operations,

        @NotEmpty(message = "至少选择一种导出格式")
        List<String> formats
) {
}
