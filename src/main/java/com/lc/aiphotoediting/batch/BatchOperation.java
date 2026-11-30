package com.lc.aiphotoediting.batch;

import java.util.Map;

/**
 * 批量处理的一步：工具名与已校验的参数。参数在创建任务时按工具 schema 过滤过，
 * 不含图层、选区等编辑会话专用字段。
 */
public record BatchOperation(String tool, Map<String, Object> params) {

    public BatchOperation {
        params = params == null ? Map.of() : Map.copyOf(params);
    }
}
