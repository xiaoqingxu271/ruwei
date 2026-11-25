package com.lc.aiphotoediting.agent.tool;

public class UnknownToolException extends RuntimeException {

    public UnknownToolException(String tool) {
        super("未知的工具：" + tool);
    }
}
