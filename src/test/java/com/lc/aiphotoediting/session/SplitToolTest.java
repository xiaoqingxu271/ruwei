package com.lc.aiphotoediting.session;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.canvas.LayerKind;
import com.lc.aiphotoediting.canvas.SplitLayers;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SplitToolTest {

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
            Assumptions.abort("MinIO 或 Redis 不可用，跳过拆层测试");
        }
    }

    @Test
    void splitsIntoBackgroundAndSubject() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);

        String runId = invoke(user, sessionId, "{\"tool\":\"split_layers\",\"params\":{}}");
        assertThat(JsonPath.read(awaitTerminal(user, runId), "$.status").toString())
                .isEqualTo("succeeded");

        String detail = detail(user, sessionId);
        assertThat((Integer) JsonPath.read(detail, "$.revision")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(detail, "$.document.layers.length()")).isEqualTo(2);
        assertThat(JsonPath.read(detail, "$.document.layers[0].id").toString())
                .isEqualTo(SplitLayers.BACKGROUND_ID.toString());
        assertThat((String) JsonPath.read(detail, "$.document.layers[0].name")).isEqualTo("背景");
        assertThat((Boolean) JsonPath.read(detail, "$.document.layers[0].locked")).isTrue();
        assertThat(JsonPath.read(detail, "$.document.layers[1].id").toString())
                .isEqualTo(SplitLayers.SUBJECT_ID.toString());
        assertThat((String) JsonPath.read(detail, "$.document.layers[1].name")).isEqualTo("主体");
        assertThat((Boolean) JsonPath.read(detail, "$.document.layers[1].locked")).isFalse();
        assertThat((String) JsonPath.read(detail, "$.current_asset_id")).isEqualTo(original);

        String backgroundId = JsonPath.read(detail, "$.document.layers[0].asset_id");
        String subjectId = JsonPath.read(detail, "$.document.layers[1].asset_id");
        assertThat(backgroundId).isNotEqualTo(subjectId);

        BufferedImage source = readAsset(user, original);
        BufferedImage background = readAsset(user, backgroundId);
        BufferedImage subject = readAsset(user, subjectId);
        assertThat(background.getWidth()).isEqualTo(64);
        assertThat(background.getHeight()).isEqualTo(48);
        assertThat(subject.getWidth()).isEqualTo(64);
        assertThat(subject.getHeight()).isEqualTo(48);
        assertThat(background.getRGB(0, 0)).isEqualTo(source.getRGB(0, 0));
        assertThat(alpha(subject, 0, 0)).isEqualTo(0);
        assertThat(alpha(subject, 32, 24)).isEqualTo(255);
    }

    @Test
    void splitIsIdempotent() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);

        String firstRun = invoke(user, sessionId, "{\"tool\":\"split_layers\",\"params\":{}}");
        awaitTerminal(user, firstRun);
        String first = detail(user, sessionId);

        String secondRun = invoke(user, sessionId, "{\"tool\":\"split_layers\",\"params\":{}}");
        assertThat(JsonPath.read(awaitTerminal(user, secondRun), "$.status").toString())
                .isEqualTo("succeeded");
        String second = detail(user, sessionId);

        assertThat((Integer) JsonPath.read(second, "$.revision")).isEqualTo(2);
        assertThat((String) JsonPath.read(second, "$.document.layers[0].asset_id"))
                .isEqualTo(JsonPath.read(first, "$.document.layers[0].asset_id").toString());
        assertThat((Integer) JsonPath.read(second, "$.document.layers.length()")).isEqualTo(2);
    }

    @Test
    void splitKeepsTextLayersAndAcceptsIncludeText() throws Exception {
        Registered user = register();
        String original = upload(user, productShot());
        String sessionId = createSession(user, original);
        addTextLayer(user, sessionId);

        String runId = invoke(user, sessionId,
                "{\"tool\":\"split_layers\",\"params\":{\"include_text\":true}}");
        assertThat(JsonPath.read(awaitTerminal(user, runId), "$.status").toString())
                .isEqualTo("succeeded");

        String detail = detail(user, sessionId);
        assertThat((Integer) JsonPath.read(detail, "$.document.layers.length()")).isEqualTo(3);
        assertThat((String) JsonPath.read(detail, "$.document.layers[2].kind")).isEqualTo("text");
        assertThat((String) JsonPath.read(detail, "$.document.layers[2].text")).isEqualTo("新品上市");
    }

    private void addTextLayer(Registered user, String sessionId) {
        LayerDocument document = sessions.document(user.userId(), UUID.fromString(sessionId));
        List<Layer> layers = new ArrayList<>(document.layers());
        layers.add(new Layer(UUID.randomUUID(), LayerKind.text, "标题", 40, 20, null,
                new Transform(4, 4, 1, 1, 0), 1.0, true, false, null,
                "新品上市", 18, "#141414"));
        sessions.applyToolDocument(user.userId(), UUID.fromString(sessionId), "set_layer_text",
                Map.of(), new LayerDocument(document.width(), document.height(), layers));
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
        String username = "split_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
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

    private static byte[] png(BufferedImage image) throws Exception {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }

    private record Registered(UUID userId, Cookie cookie) {
    }
}
