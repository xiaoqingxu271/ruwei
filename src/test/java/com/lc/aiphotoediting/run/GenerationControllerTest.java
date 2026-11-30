package com.lc.aiphotoediting.run;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.storage.StorageService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.fail;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GenerationControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StorageService storage;

    @Autowired
    private StringRedisTemplate redis;

    @BeforeEach
    void requireInfrastructure() {
        try {
            storage.ensureBucket();
            try (var connection = redis.getConnectionFactory().getConnection()) {
                connection.ping();
            }
        } catch (RuntimeException exception) {
            Assumptions.abort("MinIO 或 Redis 不可用，跳过生成链路测试");
        }
    }

    @Test
    void generatesCandidatesThroughQueue() throws Exception {
        Cookie session = register();

        MvcResult created = mvc.perform(post("/api/generations")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt":"白色马克杯放在浅木桌面","ratio":"1:1","count":2}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("queued"))
                .andExpect(jsonPath("$.prompt").value("白色马克杯放在浅木桌面"))
                .andExpect(jsonPath("$.candidates", hasSize(0)))
                .andReturn();

        String runId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        waitForTerminal(runId, session);

        mvc.perform(get("/api/runs/" + runId).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("succeeded"))
                .andExpect(jsonPath("$.progress").value(100))
                .andExpect(jsonPath("$.stage").value("已完成"))
                .andExpect(jsonPath("$.candidates", hasSize(2)))
                .andExpect(jsonPath("$.candidates[0].kind").value("generated"))
                .andExpect(jsonPath("$.candidates[0].source").value("generate"))
                .andExpect(jsonPath("$.candidates[0].width").value(1080))
                .andExpect(jsonPath("$.candidates[0].height").value(1080))
                .andExpect(jsonPath("$.candidates[0].url").value(containsString("X-Amz-Signature")));
    }

    @Test
    void usesUploadedAssetAsReference() throws Exception {
        Cookie session = register();
        MockMultipartFile file = new MockMultipartFile(
                "file", "ref.png", "image/png", png(64, 64));
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isCreated())
                .andReturn();
        String assetId = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");

        MvcResult created = mvc.perform(post("/api/generations")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt":"改成海边背景","ratio":"4:5","count":1,"reference_asset_ids":["%s"]}
                                """.formatted(assetId)))
                .andExpect(status().isAccepted())
                .andReturn();
        String runId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        waitForTerminal(runId, session);

        mvc.perform(get("/api/runs/" + runId).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("succeeded"))
                .andExpect(jsonPath("$.candidates", hasSize(1)))
                .andExpect(jsonPath("$.candidates[0].width").value(1080))
                .andExpect(jsonPath("$.candidates[0].height").value(1350));
    }

    @Test
    void rejectsUnknownReference() throws Exception {
        Cookie session = register();

        mvc.perform(post("/api/generations")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt":"改背景","reference_asset_ids":["%s"]}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("参考图不存在"));
    }

    @Test
    void validatesInput() throws Exception {
        Cookie session = register();

        mvc.perform(post("/api/generations")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"   \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("提示词不能为空"));

        mvc.perform(post("/api/generations")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"猫\",\"count\":7}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("生成数量需在 1–6 之间"));

        mvc.perform(post("/api/generations")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"猫\",\"ratio\":\"2:1\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("不支持的画幅比例"));
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(post("/api/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"猫\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/runs/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/runs/" + UUID.randomUUID() + "/cancel"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cancelReturnsTheRunAndIsIdempotent() throws Exception {
        Cookie session = register();
        MvcResult created = mvc.perform(post("/api/generations")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"猫\",\"count\":1}"))
                .andExpect(status().isAccepted())
                .andReturn();
        String runId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        waitForTerminal(runId, session);

        mvc.perform(post("/api/runs/" + runId + "/cancel").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(runId))
                .andExpect(jsonPath("$.status").value("succeeded"));

        mvc.perform(post("/api/runs/" + UUID.randomUUID() + "/cancel").cookie(session))
                .andExpect(status().isNotFound());
    }

    @Test
    void hidesOtherUsersRuns() throws Exception {
        Cookie owner = register();
        Cookie other = register();

        MvcResult created = mvc.perform(post("/api/generations")
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"猫\",\"count\":1}"))
                .andExpect(status().isAccepted())
                .andReturn();
        String runId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        waitForTerminal(runId, owner);

        mvc.perform(get("/api/runs/" + runId).cookie(other))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("任务不存在"));
    }

    private void waitForTerminal(String runId, Cookie session) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (System.nanoTime() < deadline) {
            MvcResult result = mvc.perform(get("/api/runs/" + runId).cookie(session))
                    .andExpect(status().isOk())
                    .andReturn();
            String status = JsonPath.read(result.getResponse().getContentAsString(), "$.status");
            if ("succeeded".equals(status) || "failed".equals(status) || "canceled".equals(status)) {
                return;
            }
            Thread.sleep(100);
        }
        fail("任务未在 15 秒内结束：" + runId);
    }

    private Cookie register() throws Exception {
        String username = "gen_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return result.getResponse().getCookie("session");
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
