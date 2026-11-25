package com.lc.aiphotoediting.agent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 规划模型点名的一次工具调用，尚未经过服务端校验。
 */
public record ToolCall(String tool, Map<String, Object> params) {

    public ToolCall {
        params = params == null ? Map.of() : Map.copyOf(new LinkedHashMap<>(params));
    }
}
