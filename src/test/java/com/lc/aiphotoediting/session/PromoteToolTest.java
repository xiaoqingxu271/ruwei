package com.lc.aiphotoediting.session;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.security.JwtService;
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
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PromoteToolTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StorageService storage;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private AssetService assets;

    @Autowired
    private JwtService jwt;

    @BeforeEach
    void requireInfrastructure() {
        try {
            storage.ensureBucket();
            try (var connection = redis.getConnectionFactory().getConnection()) {
                connection.ping();
            }
        } catch (RuntimeException exception) {
            Assumptions.abort("MinIO 或 Redis 不可用，跳过提升图层测试");
        }
    }

    @Test
    void promotesSelectionToObjectLayer() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);
        String maskId = selectPoint(user, sessionId, 1, 0.5, 0.5);

        String runId = invoke(user, sessionId, """
                {"tool":"promote_object_to_layer","params":{
                  "mask_asset_id":"%s","revision":1,"name":"红方块"}}
                """.formatted(maskId));
        assertThat(JsonPath.read(awaitTerminal(user, runId), "$.status").toString())
                .isEqualTo("succeeded");

        String detail = detail(user, sessionId);
        assertThat((Integer) JsonPath.read(detail, "$.revision")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(detail, "$.document.layers.length()")).isEqualTo(2);
        assertThat((String) JsonPath.read(detail, "$.document.layers[0].name")).isEqualTo("背景");
        assertThat((String) JsonPath.read(detail, "$.document.layers[1].name")).isEqualTo("红方块");
        assertThat(((Number) JsonPath.read(detail, "$.document.layers[1].transform.x"))
                .doubleValue()).isEqualTo(20.0);
        assertThat(((Number) JsonPath.read(detail, "$.document.layers[1].transform.y"))
                .doubleValue()).isEqualTo(12.0);
        assertThat((Integer) JsonPath.read(detail, "$.document.layers[1].width")).isEqualTo(40);
        assertThat((Integer) JsonPath.read(detail, "$.document.layers[1].height")).isEqualTo(40);
        assertThat((String) JsonPath.read(detail, "$.document.layers[1].source_hash")).isNotBlank();

        String backgroundId = JsonPath.read(detail, "$.document.layers[0].asset_id");
        String objectId = JsonPath.read(detail, "$.document.layers[1].asset_id");
        BufferedImage source = readAsset(user, original);
        assertThat(readAsset(user, backgroundId).getRGB(0, 0)).isEqualTo(source.getRGB(0, 0));
        assertThat(alpha(readAsset(user, objectId), 12, 12)).isEqualTo(255);

        mvc.perform(get("/api/sessions/" + sessionId + "/selection").cookie(user.cookie()))
                .andExpect(status().isNoContent());
    }

    @Test
    void promoteWithoutSelectionFails() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);

        String runId = invoke(user, sessionId,
                "{\"tool\":\"promote_object_to_layer\",\"params\":{}}");
        assertThat(awaitTerminal(user, runId)).contains("请先点选或涂抹");
    }

    @Test
    void promoteIsIdempotent() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);
        String firstMask = selectPoint(user, sessionId, 1, 0.5, 0.5);
        String firstRun = invoke(user, sessionId, """
                {"tool":"promote_object_to_layer","params":{
                  "mask_asset_id":"%s","revision":1}}
                """.formatted(firstMask));
        awaitTerminal(user, firstRun);

        String secondMask = selectPoint(user, sessionId, 2, 0.5, 0.5);
        String secondRun = invoke(user, sessionId, """
                {"tool":"promote_object_to_layer","params":{
                  "mask_asset_id":"%s","revision":2}}
                """.formatted(secondMask));
        assertThat(JsonPath.read(awaitTerminal(user, secondRun), "$.status").toString())
                .isEqualTo("succeeded");

        String detail = detail(user, sessionId);
        assertThat((Integer) JsonPath.read(detail, "$.revision")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(detail, "$.document.layers.length()")).isEqualTo(2);
        mvc.perform(get("/api/sessions/" + sessionId + "/selection").cookie(user.cookie()))
                .andExpect(status().isNoContent());
    }

    @Test
    void promoteOntoSplitPunchesExistingLayers() throws Exception {
        Registered user = register();
        String original = upload(user, twoObjectShot());
        String sessionId = createSession(user, original);
        String splitRun = invoke(user, sessionId, "{\"tool\":\"split_layers\",\"params\":{}}");
        awaitTerminal(user, splitRun);

        String splitDetail = detail(user, sessionId);
        String subjectId = JsonPath.read(splitDetail, "$.document.layers[1].asset_id");
        String backgroundId = JsonPath.read(splitDetail, "$.document.layers[0].asset_id");
        String maskId = selectPoint(user, sessionId, 2, 0.75, 0.45);
        String runId = invoke(user, sessionId, """
                {"tool":"promote_object_to_layer","params":{
                  "mask_asset_id":"%s","revision":2}}
                """.formatted(maskId));
        assertThat(JsonPath.read(awaitTerminal(user, runId), "$.status").toString())
                .isEqualTo("succeeded");

        String detail = detail(user, sessionId);
        assertThat((Integer) JsonPath.read(detail, "$.revision")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(detail, "$.document.layers.length()")).isEqualTo(3);
        String nextSubject = JsonPath.read(detail, "$.document.layers[1].asset_id");
        String nextBackground = JsonPath.read(detail, "$.document.layers[0].asset_id");
        assertThat(nextSubject).isNotEqualTo(subjectId);
        assertThat(nextBackground).isNotEqualTo(backgroundId);

        assertThat(alpha(readAsset(user, nextSubject), 72, 32)).isEqualTo(0);
        BufferedImage before = readAsset(user, backgroundId);
        assertThat(readAsset(user, nextBackground).getRGB(0, 0)).isEqualTo(before.getRGB(0, 0));
        assertThat(readAsset(user, JsonPath.read(detail, "$.document.layers[2].asset_id")).getWidth())
                .isEqualTo(32);
    }

    private String selectPoint(Registered user, String sessionId, int revision,
                               double x, double y) throws Exception {
        String body = mvc.perform(post("/api/sessions/" + sessionId + "/selection")
                        .cookie(user.cookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":%d,\"points\":[{\"x\":%s,\"y\":%s}]}"
                                .formatted(revision, x, y)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.mask.id");
    }

    private String invoke(Registered user, String sessionId, String body) throws Exception {
        MvcResult submitted = mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(user.cookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andReturn();
        return JsonPath.read(submitted.getResponse().getContentAsString(), "$.run.id");
    }

    private String awaitTerminal(Registered user, String runId) throws Exception {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            String body = mvc.perform(get("/api/runs/" + runId).cookie(user.cookie()))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            String status = JsonPath.read(body, "$.status");
            if ("succeeded".equals(status) || "failed".equals(status)
                    || "canceled".equals(status)) {
                return body;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("任务未在 15 秒内完成：" + runId);
    }

    private String detail(Registered user, String sessionId) throws Exception {
        return mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String createSession(Registered user, String assetId) throws Exception {
        MvcResult created = mvc.perform(post("/api/sessions")
                        .cookie(user.cookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + assetId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    }

    private String upload(Registered user, byte[] data) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "source.png", "image/png", data);
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(user.cookie()))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
    }

    private Registered register() throws Exception {
        String username = "promote_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID userId = jwt.read(result.getResponse().getCookie("session").getValue()).orElseThrow();
        return new Registered(userId, result.getResponse().getCookie("session"));
    }

    private BufferedImage readAsset(Registered user, String assetId) throws Exception {
        Asset asset = assets.findForUser(UUID.fromString(assetId), user.userId()).orElseThrow();
        try (InputStream input = storage.get(asset.getStorageKey())) {
            return ImageIO.read(new ByteArrayInputStream(input.readAllBytes()));
        }
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >>> 24;
    }

    private static byte[] productShot() throws Exception {
        BufferedImage image = new BufferedImage(96, 72, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 96, 72);
            graphics.setColor(new Color(200, 40, 40));
            graphics.fillRect(20, 12, 40, 40);
        } finally {
            graphics.dispose();
        }
        return png(image);
    }

    private static byte[] twoObjectShot() throws Exception {
        BufferedImage image = new BufferedImage(96, 72, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 96, 72);
            graphics.setColor(new Color(200, 40, 40));
            graphics.fillRect(8, 8, 40, 40);
            graphics.setColor(new Color(40, 80, 200));
            graphics.fillRect(56, 16, 32, 32);
        } finally {
            graphics.dispose();
        }
        return png(image);
    }

    private static byte[] png(BufferedImage image) throws Exception {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }

    private record Registered(UUID userId, Cookie cookie) {
    }
}
