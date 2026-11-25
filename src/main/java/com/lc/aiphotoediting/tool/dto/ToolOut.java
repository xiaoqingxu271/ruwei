package com.lc.aiphotoediting.tool.dto;

import com.lc.aiphotoediting.agent.tool.ToolSpec;

import java.util.Map;

/**
 * 工具元数据。前端工具栏与 Agent 规划器都从这份描述出发。
 */
public record ToolOut(
        String name,
        String label,
        String description,
        Map<String, Object> schema,
        boolean queued,
        boolean sessionRequired,
        boolean needsApproval
) {

    public static ToolOut from(ToolSpec spec) {
        return new ToolOut(
                spec.name(),
                spec.label(),
                spec.description(),
                spec.schema(),
                spec.queued(),
                spec.sessionRequired(),
                spec.needsApproval());
    }
}
