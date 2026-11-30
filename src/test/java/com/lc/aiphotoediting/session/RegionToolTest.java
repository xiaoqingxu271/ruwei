package com.lc.aiphotoediting.session;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.canvas.LayerKind;
import com.lc.aiphotoediting.canvas.Transform;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RegionToolTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StorageService storage;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private SessionService sessions;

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
            Assumptions.abort("MinIO 或 Redis 不可用，跳过局部编辑测试");
        }
    }

    @Test
    void eraseRegionOnlyChangesInsideMaskAndClearsSelection() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);
        String maskId = selectPoint(user, sessionId, 0.5, 0.5);

        String runId = invoke(user, sessionId, """
                {"tool":"erase_region","params":{
                  "mask_asset_id":"%s","revision":1,"prompt":"红色方块"}}
                """.formatted(maskId));
        String body = awaitTerminal(user, runId);
        assertThat(JsonPath.read(body, "$.status").toString()).isEqualTo("succeeded");

        String detail = detail(user, sessionId);
        assertThat((Integer) JsonPath.read(detail, "$.revision")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(detail, "$.assets.length()")).isEqualTo(2);
        String current = JsonPath.read(detail, "$.current_asset_id");
        assertThat(current).isNotEqualTo(original);
        assertThat((String) JsonPath.read(detail, "$.document.layers[0].asset_id"))
                .isEqualTo(current);

        BufferedImage before = readAsset(user, original);
        BufferedImage after = readAsset(user, current);
        assertThat(after.getRGB(0, 0)).isEqualTo(before.getRGB(0, 0));
        assertThat(after.getRGB(21, 13)).isNotEqualTo(before.getRGB(21, 13));

        mvc.perform(get("/api/sessions/" + sessionId + "/selection").cookie(user.cookie()))
                .andExpect(status().isNoContent());
    }

    @Test
    void replaceRegionUsesPromptAndRequiresIt() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);
        String maskId = selectPoint(user, sessionId, 0.5, 0.5);

        String runId = invoke(user, sessionId, """
                {"tool":"replace_region","params":{
                  "mask_asset_id":"%s","revision":1,"prompt":"改成蓝色"}}
                """.formatted(maskId));
        String body = awaitTerminal(user, runId);
        assertThat(JsonPath.read(body, "$.status").toString()).isEqualTo("succeeded");

        mvc.perform(get("/api/sessions/" + sessionId + "/history").cookie(user.cookie()))
                .andExpect(jsonPath("$[0].action").value("replace_region"))
                .andExpect(jsonPath("$[0].params.prompt").value("改成蓝色"));

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(user.cookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tool\":\"replace_region\",\"params\":{\"revision\":2}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("缺少参数：提示词"));
    }

    @Test
    void usesCurrentSelectionWhenNoMaskIdIsGiven() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);
        selectPoint(user, sessionId, 0.5, 0.5);

        String runId = invoke(user, sessionId, """
                {"tool":"erase_region","params":{}}
                """);
        String body = awaitTerminal(user, runId);

        assertThat(JsonPath.read(body, "$.status").toString()).isEqualTo("succeeded");
        mvc.perform(get("/api/sessions/" + sessionId + "/selection").cookie(user.cookie()))
                .andExpect(status().isNoContent());
    }

    @Test
    void rejectsRevisionThatNoLongerMatches() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);
        String maskId = selectPoint(user, sessionId, 0.5, 0.5);

        String runId = invoke(user, sessionId, """
                {"tool":"erase_region","params":{
                  "mask_asset_id":"%s","revision":2}}
                """.formatted(maskId));
        String body = awaitTerminal(user, runId);

        assertThat(JsonPath.read(body, "$.status").toString()).isEqualTo("failed");
        assertThat(JsonPath.read(body, "$.error").toString()).contains("选区已过期");

        mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.assets", hasSize(1)));
    }

    @Test
    void layeredSelectionTargetsTopmostLayerUnderMask() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String extra = upload(user, solid(32, 32, new Color(40, 90, 200)));
        String sessionId = createSession(user, original);
        addImageLayer(user, sessionId, extra);

        String runId = invoke(user, sessionId, """
                {"tool":"erase_region","params":{"revision":2}}
                """);
        String body = awaitTerminal(user, runId);
        assertThat(JsonPath.read(body, "$.status").toString()).isEqualTo("succeeded");

        String detail = detail(user, sessionId);
        assertThat((Integer) JsonPath.read(detail, "$.revision")).isEqualTo(3);
        assertThat((String) JsonPath.read(detail, "$.document.layers[0].asset_id"))
                .isEqualTo(original);
        assertThat((String) JsonPath.read(detail, "$.document.layers[1].asset_id"))
                .isNotEqualTo(extra);
        assertThat((String) JsonPath.read(detail, "$.current_asset_id"))
                .isEqualTo(original);
    }

    @Test
    void reportsWhenSelectionMissesNamedLayer() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String extra = upload(user, solid(32, 32, new Color(40, 90, 200)));
        String sessionId = createSession(user, original);
        addImageLayer(user, sessionId, extra);
        selectPoint(user, sessionId, 0.9, 0.9);
        String layerId = topLayerId(user, sessionId);

        String runId = invoke(user, sessionId, """
                {"tool":"erase_region","params":{"revision":2,"layer_id":"%s"}}
                """.formatted(layerId));
        String body = awaitTerminal(user, runId);

        assertThat(JsonPath.read(body, "$.status").toString()).isEqualTo("failed");
        assertThat(JsonPath.read(body, "$.error").toString())
                .contains("选区没有覆盖到该图层");
    }

    private String selectPoint(Registered user, String sessionId, double x, double y)
            throws Exception {
        int revision = JsonPath.read(detail(user, sessionId), "$.revision");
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

    private void addImageLayer(Registered user, String sessionId, String assetId) {
        LayerDocument document = sessions.document(user.userId(), UUID.fromString(sessionId));
        List<Layer> layers = new ArrayList<>(document.layers());
        layers.add(new Layer(
                UUID.randomUUID(), LayerKind.image, "贴图", 32, 32,
                UUID.fromString(assetId), new Transform(0, 0, 1, 1, 0),
                1.0, true, false, null, null, null, null));
        sessions.applyToolDocument(user.userId(), UUID.fromString(sessionId), "split_layers",
                Map.of(), new LayerDocument(document.width(), document.height(), layers));
    }

    private String topLayerId(Registered user, String sessionId) {
        LayerDocument document = sessions.document(user.userId(), UUID.fromString(sessionId));
        return document.layers().get(document.layers().size() - 1).id().toString();
    }

    private BufferedImage readAsset(Registered user, String assetId) throws Exception {
        Asset asset = assets.findForUser(UUID.fromString(assetId), user.userId()).orElseThrow();
        try (InputStream input = storage.get(asset.getStorageKey())) {
            return ImageIO.read(new ByteArrayInputStream(input.readAllBytes()));
        }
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
        String username = "reg_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID userId = jwt.read(result.getResponse().getCookie("session").getValue()).orElseThrow();
        return new Registered(userId, result.getResponse().getCookie("session"));
    }

    private static byte[] productShot() throws Exception {
        BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 64, 48);
            graphics.setColor(new Color(200, 40, 40));
            graphics.fillRect(20, 12, 24, 24);
        } finally {
            graphics.dispose();
        }
        return png(image);
    }

    private static byte[] solid(int width, int height, Color color) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, width, height);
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
