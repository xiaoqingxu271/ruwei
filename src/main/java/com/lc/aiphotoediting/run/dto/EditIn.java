package com.lc.aiphotoediting.run.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * 图生图请求。{@code ratio} 为空时保持原图比例，只把边长缩放到编辑接口允许的范围。
 */
public record EditIn(
        @NotNull(message = "图片不能为空")
        UUID imageAssetId,

        @NotBlank(message = "提示词不能为空")
        @Size(max = 1500, message = "提示词最多 1500 字")
        String prompt,

        @Pattern(regexp = "1:1|4:5|3:4|9:16|16:9", message = "不支持的画幅比例")
        String ratio,

        @Min(value = 1, message = "生成数量需在 1–6 之间")
        @Max(value = 6, message = "生成数量需在 1–6 之间")
        Integer count,

        @Size(max = 1500, message = "排除项最多 1500 字")
        String negativePrompt
) {

    public EditIn {
        prompt = prompt == null ? null : prompt.strip();
        ratio = ratio == null || ratio.isBlank() ? null : ratio.strip();
        count = count == null ? 1 : count;
        negativePrompt = negativePrompt == null || negativePrompt.isBlank()
                ? null
                : negativePrompt.strip();
    }
}
