package com.lc.aiphotoediting.session.dto;

import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SessionPatchIn(
        @Size(max = 200, message = "标题最多 200 字")
        String title,

        UUID currentAssetId
) {

    public SessionPatchIn {
        title = title == null || title.isBlank() ? null : title.strip();
    }
}
