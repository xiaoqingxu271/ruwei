package com.lc.aiphotoediting.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 前端构建产物在容器里由后端同源托管：页面路由无需登录即可打开，接口仍然必须认证。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SpaControllerTest {

    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @ValueSource(strings = {
            "/auth",
            "/create",
            "/editor",
            "/editor/6f1c2a4e-0000-0000-0000-000000000000",
            "/marketing",
            "/marketing/6f1c2a4e-0000-0000-0000-000000000000",
            "/batch",
            "/batch/6f1c2a4e-0000-0000-0000-000000000000",
            "/candidates/6f1c2a4e-0000-0000-0000-000000000000"
    })
    void spaRoutesForwardToIndexWithoutLogin(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void staticAssetsArePublic() throws Exception {
        // 资产不存在时也是 404，而不是 401：说明安全规则放行了 /assets/**。
        mvc.perform(get("/assets/missing.js"))
                .andExpect(status().isNotFound());
    }

    @Test
    void apiStillRequiresLogin() throws Exception {
        mvc.perform(get("/api/sessions"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/assets"))
                .andExpect(status().isUnauthorized());
    }
}
