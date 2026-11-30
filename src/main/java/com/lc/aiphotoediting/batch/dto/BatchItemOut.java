package com.lc.aiphotoediting.batch.dto;

import com.lc.aiphotoediting.asset.dto.AssetOut;

import java.util.List;

/** 一张图的批量处理结果：输入素材、状态、失败原因与所选格式的产物。 */
public record BatchItemOut(
        AssetOut source,
        String status,
        String error,
        List<AssetOut> outputs
) {
}
