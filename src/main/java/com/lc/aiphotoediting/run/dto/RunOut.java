package com.lc.aiphotoediting.run.dto;

import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.run.ToolRun;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record RunOut(
        UUID id,
        String tool,
        String status,
        int progress,
        String stage,
        String error,
        String prompt,
        List<AssetOut> candidates,
        Map<String, Object> result
) {

    public static RunOut of(ToolRun run, List<AssetOut> candidates) {
        Object prompt = run.getParams().get("prompt");
        return new RunOut(
                run.getId(),
                run.getTool(),
                run.getStatus().name(),
                run.getProgress(),
                run.getStage(),
                run.getError(),
                prompt == null ? null : prompt.toString(),
                candidates == null ? List.of() : candidates,
                run.getResult());
    }
}
