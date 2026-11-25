package com.lc.aiphotoediting.tool;

import com.lc.aiphotoediting.run.ToolRun;

import java.util.Map;

/**
 * 工具的业务实现。状态流转、进度上报和失败兜底由 {@link ToolRunExecutor} 统一负责。
 */
public interface ToolHandler {

    String tool();

    Map<String, Object> execute(ToolRun run);
}
