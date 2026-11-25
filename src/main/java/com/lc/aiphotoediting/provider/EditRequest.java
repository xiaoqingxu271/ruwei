package com.lc.aiphotoediting.provider;

/**
 * 按提示词改已有图片。{@code width}/{@code height} 有值时同时改画幅，用于扩图。
 */
public record EditRequest(
        String prompt,
        byte[] image,
        int count,
        Integer width,
        Integer height,
        String negativePrompt
) {

    public EditRequest {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("提示词不能为空");
        }
        if (image == null || image.length == 0) {
            throw new IllegalArgumentException("原始图片不能为空");
        }
        if (count < 1 || count > 8) {
            throw new IllegalArgumentException("单次生成数量需在 1–8 之间");
        }
        if ((width != null && width <= 0) || (height != null && height <= 0)) {
            throw new IllegalArgumentException("画幅宽高必须为正数");
        }
    }

    public static EditRequest of(String prompt, byte[] image) {
        return new EditRequest(prompt, image, 1, null, null, null);
    }
}
