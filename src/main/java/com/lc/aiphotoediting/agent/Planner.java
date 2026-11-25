package com.lc.aiphotoediting.agent;

/**
 * 把一句中文指令规划成工具调用。实现可以是真实模型，也可以是规则 Mock。
 */
public interface Planner {

    PlanResult plan(String goal, String brief);
}
