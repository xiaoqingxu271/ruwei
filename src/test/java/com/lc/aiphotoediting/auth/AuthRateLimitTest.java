package com.lc.aiphotoediting.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.limits.enabled=true",
        "app.limits.login-per-five-minutes=2",
        "app.limits.register-per-hour=2",
        "app.limits.runs-per-hour=100",
        "app.limits.max-active-runs=100"
})
class AuthRateLimitTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StringRedisTemplate redis;

    private final String ip = "198.51.100." + Math.abs(UUID.randomUUID().hashCode() % 200);

    @AfterEach
    void cleanUp() {
        redis.delete("rate:auth:login:" + ip);
        redis.delete("rate:auth:register:" + ip);
    }

    @Test
    void loginAttemptsAreThrottledPerClient() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/api/auth/login")
                            .header("X-Real-IP", ip)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(credentials("missing_user", "wrong-password")))
                    .andExpect(status().isUnauthorized());
        }

        mvc.perform(post("/api/auth/login")
                        .header("X-Real-IP", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("missing_user", "wrong-password")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail", containsString("登录过于频繁")));
    }

    @Test
    void registrationsAreThrottledPerClient() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/api/auth/register")
                            .header("X-Real-IP", ip)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(credentials("rate_user_" + UUID.randomUUID().toString()
                                    .substring(0, 8), "secret123")))
                    .andExpect(status().isCreated());
        }

        mvc.perform(post("/api/auth/register")
                        .header("X-Real-IP", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("rate_user_" + UUID.randomUUID().toString()
                                .substring(0, 8), "secret123")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail", containsString("注册过于频繁")));
    }

    private static String credentials(String username, String password) {
        return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }
}
