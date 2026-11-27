package com.lc.aiphotoediting.agent;

/**
 * 规划过程中的阶段性事件。流式端点把它们转成 SSE 事件；
 * 普通请求使用 {@link #NONE}，不产生任何副作用。
 */
public interface PlanListener {

    PlanListener NONE = new PlanListener() {
    };

    /** 粗粒度阶段变化，例如「正在理解需求」。 */
    default void phase(String text) {
    }

    /** 模型流式输出的思考或说明片段。 */
    default void thinking(String delta) {
    }

    /** 模型开始生成某一步工具调用。 */
    default void step(String tool, String label) {
    }

    static PlanListener orNone(PlanListener listener) {
        return listener == null ? NONE : listener;
    }
}
