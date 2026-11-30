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
class EditControllerTest {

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
            Assumptions.abort("MinIO 或 Redis 不可用，跳过编辑链路测试");
        }
    }

    @Test
    void editsUploadedAssetThroughQueue() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(64, 64));

        MvcResult created = mvc.perform(post("/api/edits")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"image_asset_id":"%s","prompt":"改成水彩画风格","ratio":"4:5","count":1}
                                """.formatted(assetId)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("queued"))
                .andExpect(jsonPath("$.prompt").value("改成水彩画风格"))
                .andReturn();

        String runId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        waitForTerminal(runId, session);

        mvc.perform(get("/api/runs/" + runId).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("succeeded"))
                .andExpect(jsonPath("$.progress").value(100))
                .andExpect(jsonPath("$.result.source_asset_id").value(assetId))
                .andExpect(jsonPath("$.candidates", hasSize(1)))
                .andExpect(jsonPath("$.candidates[0].kind").value("generated"))
                .andExpect(jsonPath("$.candidates[0].source").value("tool"))
                .andExpect(jsonPath("$.candidates[0].width").value(1080))
                .andExpect(jsonPath("$.candidates[0].height").value(1350))
                .andExpect(jsonPath("$.candidates[0].url").value(containsString("X-Amz-Signature")));
    }

    @Test
    void keepsOriginalRatioWhenRatioOmitted() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(64, 64));

        MvcResult created = mvc.perform(post("/api/edits")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"image_asset_id":"%s","prompt":"加一点暖色"}
                                """.formatted(assetId)))
                .andExpect(status().isAccepted())
                .andReturn();
        String runId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        waitForTerminal(runId, session);

        mvc.perform(get("/api/runs/" + runId).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("succeeded"))
                .andExpect(jsonPath("$.candidates[0].width").value(512))
                .andExpect(jsonPath("$.candidates[0].height").value(512));
    }

    @Test
    void upscalesAssetThroughQueue() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(80, 60));

        MvcResult created = mvc.perform(post("/api/upscales")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"asset_id":"%s","scale":2}
                                """.formatted(assetId)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("queued"))
                .andReturn();

        String runId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        waitForTerminal(runId, session);

        mvc.perform(get("/api/runs/" + runId).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("succeeded"))
                .andExpect(jsonPath("$.candidates", hasSize(1)))
                .andExpect(jsonPath("$.candidates[0].kind").value("generated"))
                .andExpect(jsonPath("$.candidates[0].source").value("tool"))
                .andExpect(jsonPath("$.candidates[0].width").value(160))
                .andExpect(jsonPath("$.candidates[0].height").value(120));
    }

    @Test
    void rejectsUnknownAsset() throws Exception {
        Cookie session = register();

        mvc.perform(post("/api/edits")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"image_asset_id":"%s","prompt":"改背景"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("图片不存在"));

        mvc.perform(post("/api/upscales")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"asset_id":"%s"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("图片不存在"));
    }

    @Test
    void hidesOtherUsersAssets() throws Exception {
        Cookie owner = register();
        Cookie other = register();
        String assetId = upload(owner, png(64, 64));

        mvc.perform(post("/api/edits")
                        .cookie(other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"image_asset_id":"%s","prompt":"改背景"}
                                """.formatted(assetId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("图片不存在"));
    }

    @Test
    void validatesInput() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(64, 64));

        mvc.perform(post("/api/edits")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"image_asset_id":"%s","prompt":"   "}
                                """.formatted(assetId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("提示词不能为空"));

        mvc.perform(post("/api/edits")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"猫\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("图片不能为空"));

        mvc.perform(post("/api/upscales")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"asset_id":"%s","scale":9}
                                """.formatted(assetId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("放大倍数需在 2–4 之间"));
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(post("/api/edits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"image_asset_id\":\"" + UUID.randomUUID() + "\",\"prompt\":\"猫\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/upscales")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"asset_id\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    private String upload(Cookie session, byte[] data) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "source.png", "image/png", data);
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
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
        String username = "edit_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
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
