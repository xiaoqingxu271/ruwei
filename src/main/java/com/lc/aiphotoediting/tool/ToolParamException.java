package com.lc.aiphotoediting.tool;

/**
 * 工具参数不合法。消息可直接展示给用户，统一映射为 422。
 */
public class ToolParamException extends RuntimeException {

    public ToolParamException(String message) {
        super(message);
    }
}
