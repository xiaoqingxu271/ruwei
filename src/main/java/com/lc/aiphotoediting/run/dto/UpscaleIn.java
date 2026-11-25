package com.lc.aiphotoediting.run.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * 放大请求。当前实现是本地双三次插值，不调用模型。
 */
public record UpscaleIn(
        @NotNull(message = "图片不能为空")
        UUID assetId,

        @Min(value = 2, message = "放大倍数需在 2–4 之间")
        @Max(value = 4, message = "放大倍数需在 2–4 之间")
        Integer scale
) {

    public UpscaleIn {
        scale = scale == null ? 2 : scale;
    }
}
