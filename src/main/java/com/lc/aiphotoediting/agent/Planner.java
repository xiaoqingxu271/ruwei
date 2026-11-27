package com.lc.aiphotoediting.agent;

/**
 * 把一句中文指令规划成工具调用。实现可以是真实模型，也可以是规则 Mock。
 */
public interface Planner {

    PlanResult plan(String goal, String brief);

    /**
     * 支持流式进度的规划。默认实现忽略进度，保证 Mock 与旧实现无需改动。
     */
    default PlanResult plan(String goal, String brief, PlanListener listener) {
        return plan(goal, brief);
    }
}
