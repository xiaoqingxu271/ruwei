package com.lc.aiphotoediting.session.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record SessionCreateIn(
        @NotNull(message = "当前图片不能为空")
        UUID currentAssetId,

        @Size(max = 50, message = "图片墙最多 50 张")
        List<UUID> assetIds,

        @Size(max = 200, message = "标题最多 200 字")
        String title
) {

    public SessionCreateIn {
        assetIds = assetIds == null ? List.of() : List.copyOf(assetIds);
        title = title == null || title.isBlank() ? null : title.strip();
    }
}
