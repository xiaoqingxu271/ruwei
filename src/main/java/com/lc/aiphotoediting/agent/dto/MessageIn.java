package com.lc.aiphotoediting.agent.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MessageIn(
        @NotBlank(message = "指令不能为空")
        @Size(max = 1000, message = "指令最多 1000 字")
        String text
) {

    public MessageIn {
        text = text == null ? null : text.strip();
    }
}
