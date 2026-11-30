package com.lc.aiphotoediting.session;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.auth.UserRepository;
import com.lc.aiphotoediting.canvas.Layer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.canvas.Transform;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.dto.SessionDetailOut;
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
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
class SessionWritebackTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StorageService storage;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private SessionService sessions;

    @Autowired
    private SessionRunRecorder recorder;

    @Autowired
    private ToolRunService runs;

    @Autowired
    private UserRepository users;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void requireInfrastructure() {
        try {
            storage.ensureBucket();
            try (var connection = redis.getConnectionFactory().getConnection()) {
                connection.ping();
            }
        } catch (RuntimeException exception) {
            Assumptions.abort("MinIO 或 Redis 不可用，跳过写回测试");
        }
    }

    @Test
    void adoptsProducedAssetAsCurrentImage() throws Exception {
        Registered user = register();
        String original = upload(user.cookie(), png(640, 480));
        String sessionId = newSession(user.cookie(), original);
        String produced = upload(user.cookie(), png(320, 240));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("asset_ids", List.of(produced));
        result.put("adopt_asset_id", produced);
        recorder.record(run(user, sessionId), result);

        mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.current_asset_id").value(produced))
                .andExpect(jsonPath("$.document.layers[0].asset_id").value(produced))
                .andExpect(jsonPath("$.assets").value(hasSize(2)))
                .andExpect(jsonPath("$.can_undo").value(true));
    }

    @Test
    void wallOnlyResultStillWritesHistoryAndBumpsRevision() throws Exception {
        Registered user = register();
        String original = upload(user.cookie(), png(640, 480));
        String sessionId = newSession(user.cookie(), original);
        String produced = upload(user.cookie(), png(320, 240));

        recorder.record(run(user, sessionId),
                Map.of("asset_ids", List.of(produced)));

        mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.current_asset_id").value(original))
                .andExpect(jsonPath("$.assets").value(hasSize(2)))
                .andExpect(jsonPath("$.can_undo").value(true));

        mvc.perform(get("/api/sessions/" + sessionId + "/history").cookie(user.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("flip_layer"));
    }

    @Test
    void appliesReturnedDocumentWithoutTouchingCurrentImage() throws Exception {
        Registered user = register();
        String original = upload(user.cookie(), png(640, 480));
        String sessionId = newSession(user.cookie(), original);
        UUID userId = userId(user);

        SessionDetailOut detail = sessions.detail(userId, UUID.fromString(sessionId));
        LayerDocument flipped = flipHorizontally(detail.document());
        Map<String, Object> document = objectMapper.convertValue(
                flipped, new TypeReference<Map<String, Object>>() {
                });

        recorder.record(run(user, sessionId), Map.of("document", document));

        mvc.perform(get("/api/sessions/" + sessionId).cookie(user.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.current_asset_id").value(original))
                .andExpect(jsonPath("$.document.layers[0].transform.scale_x").value(-1.0));
    }

    private static LayerDocument flipHorizontally(LayerDocument document) {
        List<Layer> layers = document.layers().stream()
                .map(layer -> layer.withTransform(new Transform(
                        layer.transform().x(), layer.transform().y(),
                        -layer.transform().scaleX(), layer.transform().scaleY(),
                        layer.transform().rotation())))
                .toList();
        return new LayerDocument(document.width(), document.height(), layers);
    }

    private ToolRun run(Registered user, String sessionId) {
        return runs.create(userId(user), UUID.fromString(sessionId),
                "flip_layer", Map.of("direction", "horizontal"));
    }

    private UUID userId(Registered user) {
        return users.findByUsername(user.username()).orElseThrow().getId();
    }

    private Registered register() throws Exception {
        String username = "wb_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return new Registered(username, result.getResponse().getCookie("session"));
    }

    private String newSession(Cookie session, String assetId) throws Exception {
        MvcResult created = mvc.perform(post("/api/sessions")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + assetId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    }

    private String upload(Cookie session, byte[] data) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "source.png", "image/png", data);
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }

    private record Registered(String username, Cookie cookie) {
    }
}
