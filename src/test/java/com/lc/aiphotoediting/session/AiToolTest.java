package com.lc.aiphotoediting.session;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.auth.UserRepository;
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
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
class AiToolTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StorageService storage;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private SessionService sessions;

    @Autowired
    private UserRepository users;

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
            Assumptions.abort("MinIO 或 Redis 不可用，跳过 AI 工具测试");
        }
    }

    @Test
    void replaceBackgroundWritesBackToBaseLayerAndAdopts() throws Exception {
        Registered user = register();
        String original = upload(user.cookie());
        String sessionId = createSession(user.cookie(), original);

        String runId = invoke(user.cookie(), sessionId, """
                {"tool":"replace_background","params":{"prompt":"浅木色桌面"}}
                """);
        awaitTerminal(user.cookie(), runId);

        mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.assets", hasSize(2)))
                .andExpect(jsonPath("$.assets[1].kind").value("generated"))
                .andExpect(jsonPath("$.current_asset_id").value(not(original)))
                .andExpect(jsonPath("$.document.layers[0].asset_id").value(not(original)));

        mvc.perform(get("/api/sessions/" + sessionId + "/history").cookie(user.cookie()))
                .andExpect(jsonPath("$[0].action").value("replace_background"))
                .andExpect(jsonPath("$[0].params.prompt").value("浅木色桌面"));
    }

    @Test
    void multipleBackgroundCandidatesOnlyFillTheWall() throws Exception {
        Registered user = register();
        String original = upload(user.cookie());
        String sessionId = createSession(user.cookie(), original);

        String runId = invoke(user.cookie(), sessionId, """
                {"tool":"replace_background","params":{"prompt":"海滩","count":2}}
                """);
        awaitTerminal(user.cookie(), runId);

        mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.assets", hasSize(3)))
                .andExpect(jsonPath("$.current_asset_id").value(original))
                .andExpect(jsonPath("$.document.layers[0].asset_id").value(original));
    }

    @Test
    void expandCanvasAdoptsNewAspectRatio() throws Exception {
        Registered user = register();
        String original = upload(user.cookie());
        String sessionId = createSession(user.cookie(), original);

        String runId = invoke(user.cookie(), sessionId, """
                {"tool":"expand_canvas","params":{"ratio":"1:1"}}
                """);
        awaitTerminal(user.cookie(), runId);

        mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.assets", hasSize(2)))
                .andExpect(jsonPath("$.current_asset_id").value(not(original)))
                .andExpect(jsonPath("$.document.width").value(64))
                .andExpect(jsonPath("$.document.height").value(64))
                .andExpect(jsonPath("$.document.layers[0].width").value(64))
                .andExpect(jsonPath("$.document.layers[0].height").value(64));
    }

    @Test
    void upscaleSessionAdoptsDoubledCanvas() throws Exception {
        Registered user = register();
        String original = upload(user.cookie());
        String sessionId = createSession(user.cookie(), original);

        String runId = invoke(user.cookie(), sessionId, """
                {"tool":"upscale_image","params":{"scale":2}}
                """);
        awaitTerminal(user.cookie(), runId);

        mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.assets", hasSize(2)))
                .andExpect(jsonPath("$.current_asset_id").value(not(original)))
                .andExpect(jsonPath("$.document.width").value(128))
                .andExpect(jsonPath("$.document.height").value(96));
    }

    @Test
    void layeredSessionOnlyAddsBackgroundCandidateToWall() throws Exception {
        Registered user = register();
        String original = upload(user.cookie());
        String extra = upload(user.cookie());
        String sessionId = createSession(user.cookie(), original);
        addImageLayer(user, sessionId, extra);

        String runId = invoke(user.cookie(), sessionId, """
                {"tool":"replace_background","params":{"prompt":"海滩"}}
                """);
        awaitTerminal(user.cookie(), runId);

        mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(jsonPath("$.revision").value(3))
                .andExpect(jsonPath("$.assets", hasSize(2)))
                .andExpect(jsonPath("$.current_asset_id").value(original))
                .andExpect(jsonPath("$.document.layers", hasSize(2)))
                .andExpect(jsonPath("$.document.layers[0].asset_id").value(original));
    }

    private void addImageLayer(Registered user, String sessionId, String assetId) {
        UUID userId = jwt.read(user.cookie().getValue()).orElseThrow();
        LayerDocument document = sessions.document(userId, UUID.fromString(sessionId));
        List<Layer> layers = new ArrayList<>(document.layers());
        layers.add(new Layer(
                UUID.randomUUID(), LayerKind.image, "贴图", 32, 32,
                UUID.fromString(assetId), new Transform(8, 8, 1, 1, 0),
                1.0, true, false, null, null, null, null));
        sessions.applyToolDocument(userId, UUID.fromString(sessionId), "split_layers",
                Map.of(), new LayerDocument(document.width(), document.height(), layers));
    }

    private String invoke(Cookie session, String sessionId, String body) throws Exception {
        MvcResult submitted = mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.run.status").value("queued"))
                .andReturn();
        return JsonPath.read(submitted.getResponse().getContentAsString(), "$.run.id");
    }

    private void awaitTerminal(Cookie session, String runId) throws Exception {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mvc.perform(get("/api/runs/" + runId).cookie(session))
                    .andExpect(status().isOk())
                    .andReturn();
            String body = result.getResponse().getContentAsString();
            String status = JsonPath.read(body, "$.status");
            if ("succeeded".equals(status)) {
                return;
            }
            if ("failed".equals(status) || "canceled".equals(status)) {
                throw new AssertionError("任务未成功：" + body);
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

    private String upload(Cookie session) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "product.png", "image/png", productShot());
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
    }

    private Registered register() throws Exception {
        String username = "ai_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return new Registered(users.findByUsername(username).orElseThrow().getId(),
                result.getResponse().getCookie("session"));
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
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }

    private record Registered(UUID userId, Cookie cookie) {
    }
}
