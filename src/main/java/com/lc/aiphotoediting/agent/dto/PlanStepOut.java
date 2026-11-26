package com.lc.aiphotoediting.agent.dto;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record PlanStepOut(
        String id,
        String tool,
        String label,
        List<String> dependsOn,
        UUID runId,
        String status,
        boolean needsApproval
) {

    @SuppressWarnings("unchecked")
    public static PlanStepOut of(Map<String, Object> step, ToolRegistry registry) {
        String tool = String.valueOf(step.get("tool"));
        Map<String, Object> params = step.get("params") instanceof Map<?, ?> map
                ? (Map<String, Object>) map
                : Map.of();
        Object rawRunId = step.get("run_id");
        UUID runId = rawRunId == null || rawRunId.toString().isBlank()
                ? null
                : UUID.fromString(rawRunId.toString());

        Object rawDepends = step.get("depends_on");
        List<String> depends = rawDepends instanceof List<?> list
                ? list.stream().map(String::valueOf).toList()
                : List.of();

        String status = step.get("status") == null
                ? (runId == null ? "pending" : "succeeded")
                : step.get("status").toString();

        return new PlanStepOut(
                String.valueOf(step.get("id")),
                tool,
                registry.labelOf(tool, params),
                depends,
                runId,
                status,
                registry.specOf(tool).needsApproval());
    }
}
