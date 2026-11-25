package com.lc.aiphotoediting.agent.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工具定义：界面与 Agent 共用的单一事实来源。
 * schema 同时用于生成模型函数签名和服务端校验提示；agentHidden 中的参数不暴露给模型。
 */
public record ToolSpec(
        String name,
        String label,
        String description,
        Map<String, Object> schema,
        Set<String> agentHidden,
        String variantParam,
        Map<String, String> variants
) {

    public ToolSpec {
        agentHidden = agentHidden == null ? Set.of() : Set.copyOf(agentHidden);
        variants = variants == null ? Map.of() : Map.copyOf(variants);
    }

    /**
     * 返回移除隐藏参数后的 JSON Schema，供规划模型使用。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> agentSchema() {
        Map<String, Object> copy = new LinkedHashMap<>(schema);
        Map<String, Object> properties = new LinkedHashMap<>(
                (Map<String, Object>) schema.get("properties"));
        agentHidden.forEach(properties::remove);
        copy.put("properties", properties);

        if (schema.get("required") instanceof List<?> required) {
            copy.put("required", required.stream()
                    .map(String::valueOf)
                    .filter(name -> !agentHidden.contains(name))
                    .toList());
        }
        return copy;
    }

    /**
     * 同一工具按参数细分说法，例如翻转分水平与垂直。
     */
    public String labelFor(Map<String, Object> params) {
        if (variantParam != null && params != null) {
            String variant = variants.get(String.valueOf(params.get(variantParam)));
            if (variant != null) {
                return variant;
            }
        }
        return label;
    }
}
