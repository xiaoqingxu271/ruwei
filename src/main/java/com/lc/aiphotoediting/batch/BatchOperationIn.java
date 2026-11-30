package com.lc.aiphotoediting.batch;

import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/** 一步批量操作；params 的合法键由对应工具的 schema 决定。 */
public record BatchOperationIn(
        @NotBlank(message = "处理步骤缺少工具名")
        String tool,
        Map<String, Object> params
) {
}
