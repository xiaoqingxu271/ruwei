package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.provider.ProviderException;

import java.util.Map;
import java.util.UUID;

/**
 * 从 {@code tool_runs.params} 读取参数的小工具，各工具处理器共用。
 */
final class HandlerParams {

    private HandlerParams() {
    }

    static String required(Map<String, Object> params, String key) {
        Object value = params.get(key);
        if (value == null || value.toString().isBlank()) {
            throw new ProviderException("缺少生成参数：" + key);
        }
        return value.toString();
    }

    static String string(Map<String, Object> params, String key, String fallback) {
        Object value = params.get(key);
        return value == null ? fallback : value.toString();
    }

    static UUID uuid(Map<String, Object> params, String key) {
        String value = required(params, key);
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new ProviderException("参数格式错误：" + key);
        }
    }

    static int intOr(Map<String, Object> params, String key, int fallback) {
        Object value = params.get(key);
        return value instanceof Number number ? number.intValue() : fallback;
    }

    static Long longOr(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value instanceof Number number ? number.longValue() : null;
    }
}
