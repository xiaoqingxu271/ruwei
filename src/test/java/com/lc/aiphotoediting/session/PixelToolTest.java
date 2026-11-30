package com.lc.aiphotoediting.session;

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
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PixelToolTest {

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
            Assumptions.abort("MinIO 或 Redis 不可用，跳过像素工具测试");
        }
    }

    @Test
    void adjustImageRunsQueuedAndAdoptsResult() throws Exception {
        Cookie session = register();
        String original = upload(session, productShot());
        String sessionId = createSession(session, original);

        MvcResult submitted = mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tool":"adjust_image","params":{"brightness":0.4}}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.run.status").value("queued"))
                .andExpect(jsonPath("$.run.tool").value("adjust_image"))
                .andExpect(jsonPath("$.session.revision").value(1))
                .andExpect(jsonPath("$.session.assets", hasSize(1)))
                .andReturn();
        String runId = JsonPath.read(submitted.getResponse().getContentAsString(), "$.run.id");

        awaitTerminal(session, runId);

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.current_asset_id").value(org.hamcrest.Matchers.not(original)))
                .andExpect(jsonPath("$.assets", hasSize(2)))
                .andExpect(jsonPath("$.assets[1].kind").value("generated"))
                .andExpect(jsonPath("$.document.layers[0].asset_id")
                        .value(org.hamcrest.Matchers.not(original)))
                .andExpect(jsonPath("$.can_undo").value(true));

        mvc.perform(get("/api/sessions/" + sessionId + "/history").cookie(session))
                .andExpect(jsonPath("$[0].action").value("adjust_image"))
                .andExpect(jsonPath("$[0].params.brightness").value(0.4));
    }

    @Test
    void removeBackgroundWritesSubjectAsset() throws Exception {
        Cookie session = register();
        String original = upload(session, productShot());
        String sessionId = createSession(session, original);

        MvcResult submitted = mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tool\":\"remove_background\",\"params\":{}}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.run.status").value("queued"))
                .andReturn();
        String runId = JsonPath.read(submitted.getResponse().getContentAsString(), "$.run.id");

        awaitTerminal(session, runId);

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.assets", hasSize(2)))
                .andExpect(jsonPath("$.assets[1].kind").value("subject"))
                .andExpect(jsonPath("$.assets[1].has_alpha").value(true))
                .andExpect(jsonPath("$.current_asset_id")
                        .value(org.hamcrest.Matchers.not(original)));
    }

    @Test
    void rejectsOutOfRangeAdjustBeforeQueueing() throws Exception {
        Cookie session = register();
        String original = upload(session, productShot());
        String sessionId = createSession(session, original);

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tool":"adjust_image","params":{"brightness":2}}
                                """))
                .andExpect(status().isUnprocessableEntity());

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.assets", hasSize(1)));
    }

    private String awaitTerminal(Cookie session, String runId) throws Exception {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mvc.perform(get("/api/runs/" + runId).cookie(session))
                    .andExpect(status().isOk())
                    .andReturn();
            String body = result.getResponse().getContentAsString();
            String status = JsonPath.read(body, "$.status");
            if ("succeeded".equals(status) || "failed".equals(status) || "canceled".equals(status)) {
                return body;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("任务未在 15 秒内完成：" + runId);
    }

    private String createSession(Cookie session, String assetId) throws Exception {
        MvcResult created = mvc.perform(post("/api/sessions")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + assetId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    }

    private String upload(Cookie session, byte[] data) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "product.png", "image/png", data);
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
    }

    private Cookie register() throws Exception {
        String username = "px_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return result.getResponse().getCookie("session");
    }

    private static byte[] productShot() throws Exception {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 64, 64);
            graphics.setColor(new Color(200, 40, 40));
            graphics.fillRect(20, 20, 24, 24);
        } finally {
            graphics.dispose();
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
