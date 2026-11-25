package com.lc.aiphotoediting.session.dto;

import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * 导出请求。{@code assetIds} 为空时导出当前画布合成图，否则按顺序打包会话内的原图。
 */
public record ExportIn(
        @Size(max = 50, message = "一次最多导出 50 张素材")
        List<UUID> assetIds
) {

    public ExportIn {
        assetIds = assetIds == null ? List.of() : List.copyOf(assetIds);
    }
}
