package com.lc.aiphotoediting.agent;

import java.util.List;

/**
 * 规划模型的原始输出：自然语言回复 + 尚未下发的工具调用。
 */
public record PlanResult(String reply, List<ToolCall> calls) {

    public PlanResult {
        reply = reply == null ? "" : reply.strip();
        calls = calls == null ? List.of() : List.copyOf(calls);
    }
}
