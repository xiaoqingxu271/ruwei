package com.lc.aiphotoediting.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record Credentials(
        @NotBlank(message = "用户名不能为空")
        @Size(min = 3, max = 32, message = "用户名长度需为 3–32 位")
        @Pattern(regexp = "^[\\p{L}\\p{N}_]{3,32}$", message = "用户名只能包含字母、数字和下划线")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(min = 6, max = 64, message = "密码长度需为 6–64 位")
        String password
) {

    public Credentials {
        username = username == null ? null : username.strip();
    }
}
