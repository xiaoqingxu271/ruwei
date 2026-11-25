package com.lc.aiphotoediting.event;

import com.lc.aiphotoediting.run.ToolRun;

import java.util.Map;

/**
 * SSE 推送与快照接口共用的任务视图，字段与前端 {@code Progress} 类型一致。
 */
public record RunSnapshot(
        String id,
        String tool,
        String status,
        int progress,
        String stage,
        String error,
        Map<String, Object> result
) {

    public static RunSnapshot of(ToolRun run) {
        return new RunSnapshot(
                run.getId().toString(),
                run.getTool(),
                run.getStatus().name(),
                run.getProgress(),
                run.getStage(),
                run.getError(),
                run.getResult());
    }
}
