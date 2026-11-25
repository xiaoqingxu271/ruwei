package com.lc.aiphotoediting.provider;

import java.util.List;

/**
 * 文生图请求。参考图以原始字节传入，由各适配器决定编码方式。
 */
public record GenerateRequest(
        String prompt,
        int width,
        int height,
        int count,
        String negativePrompt,
        Long seed,
        List<byte[]> references
) {

    public GenerateRequest {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("提示词不能为空");
        }
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("画幅宽高必须为正数");
        }
        if (count < 1 || count > 8) {
            throw new IllegalArgumentException("单次生成数量需在 1–8 之间");
        }
        references = references == null ? List.of() : List.copyOf(references);
    }

    public static GenerateRequest of(String prompt, int width, int height, int count) {
        return new GenerateRequest(prompt, width, height, count, null, null, List.of());
    }
}
