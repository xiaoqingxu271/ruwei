package com.lc.aiphotoediting.session.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.LinkedHashMap;
import java.util.Map;

public record ToolInvokeIn(
        @NotBlank(message = "工具名不能为空")
        String tool,

        Map<String, Object> params
) {

    public ToolInvokeIn {
        tool = tool == null ? null : tool.strip();
        Map<String, Object> clean = new LinkedHashMap<>();
        if (params != null) {
            params.forEach((key, value) -> {
                // 前端会把“未选中”的 layer_id 序列化成 null，按未传处理
                if (key != null && value != null) {
                    clean.put(key, value);
                }
            });
        }
        params = clean;
    }
}
