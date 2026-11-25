package com.lc.aiphotoediting.run.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record GenerateIn(
        @NotBlank(message = "提示词不能为空")
        @Size(max = 1500, message = "提示词最多 1500 字")
        String prompt,

        @Pattern(regexp = "1:1|4:5|3:4|9:16|16:9", message = "不支持的画幅比例")
        String ratio,

        @Min(value = 1, message = "生成数量需在 1–6 之间")
        @Max(value = 6, message = "生成数量需在 1–6 之间")
        Integer count,

        @Size(max = 1500, message = "排除项最多 1500 字")
        String negativePrompt,

        @Min(value = 0, message = "随机种子需在 0–2147483647 之间")
        @Max(value = Integer.MAX_VALUE, message = "随机种子需在 0–2147483647 之间")
        Integer seed,

        @Size(max = 3, message = "参考图最多 3 张")
        List<UUID> referenceAssetIds
) {

    public GenerateIn {
        prompt = prompt == null ? null : prompt.strip();
        ratio = ratio == null || ratio.isBlank() ? "1:1" : ratio.strip();
        count = count == null ? 4 : count;
        negativePrompt = negativePrompt == null || negativePrompt.isBlank()
                ? null
                : negativePrompt.strip();
        referenceAssetIds = referenceAssetIds == null ? List.of() : List.copyOf(referenceAssetIds);
    }
}
