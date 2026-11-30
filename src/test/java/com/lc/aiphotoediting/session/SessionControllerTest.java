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
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SessionControllerTest {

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
            Assumptions.abort("MinIO 或 Redis 不可用，跳过会话测试");
        }
    }

    @Test
    void rejectsMalformedPathIdsWithBadRequest() throws Exception {
        Cookie session = register();

        mvc.perform(get("/api/sessions/not-a-uuid").cookie(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("请求参数格式不正确"));
    }

    @Test
    void createsSessionWithBaseLayer() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(640, 480));

        mvc.perform(post("/api/sessions")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"current_asset_id":"%s"}
                                """.formatted(assetId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("未命名会话"))
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.original_asset_id").value(assetId))
                .andExpect(jsonPath("$.current_asset_id").value(assetId))
                .andExpect(jsonPath("$.document.width").value(640))
                .andExpect(jsonPath("$.document.height").value(480))
                .andExpect(jsonPath("$.document.layers", hasSize(1)))
                .andExpect(jsonPath("$.document.layers[0].kind").value("image"))
                .andExpect(jsonPath("$.document.layers[0].name").value("底图"))
                .andExpect(jsonPath("$.document.layers[0].locked").value(true))
                .andExpect(jsonPath("$.document.layers[0].asset_id").value(assetId))
                .andExpect(jsonPath("$.document.layers[0].transform.scale_x").value(1.0))
                .andExpect(jsonPath("$.previous_document").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.assets", hasSize(1)))
                .andExpect(jsonPath("$.assets[0].id").value(assetId))
                .andExpect(jsonPath("$.assets[0].url").value(containsString("X-Amz-Signature")))
                .andExpect(jsonPath("$.can_undo").value(false))
                .andExpect(jsonPath("$.can_redo").value(false));
    }

    @Test
    void keepsCurrentFirstThenWallOrder() throws Exception {
        Cookie session = register();
        String current = upload(session, png(64, 64));
        String extra = upload(session, png(80, 80));

        mvc.perform(post("/api/sessions")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"current_asset_id":"%s","asset_ids":["%s","%s"],"title":"海报"}
                                """.formatted(current, extra, current)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("海报"))
                .andExpect(jsonPath("$.assets", hasSize(2)))
                .andExpect(jsonPath("$.assets[0].id").value(current))
                .andExpect(jsonPath("$.assets[1].id").value(extra));
    }

    @Test
    void listsOnlyOwnSessions() throws Exception {
        Cookie owner = register();
        Cookie other = register();
        String assetId = upload(owner, png(64, 64));
        MvcResult created = mvc.perform(post("/api/sessions")
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + assetId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String sessionId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/api/sessions").cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(sessionId));

        mvc.perform(get("/api/sessions").cookie(other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mvc.perform(get("/api/sessions/" + sessionId).cookie(other))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("会话不存在"));
    }

    @Test
    void rejectsForeignOrUnknownAsset() throws Exception {
        Cookie owner = register();
        Cookie other = register();
        String assetId = upload(owner, png(64, 64));

        mvc.perform(post("/api/sessions")
                        .cookie(other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + assetId + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("图片不存在"));

        mvc.perform(post("/api/sessions")
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("图片不存在"));
    }

    @Test
    void updatesTitle() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(64, 64));
        MvcResult created = mvc.perform(post("/api/sessions")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + assetId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String sessionId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        mvc.perform(patch("/api/sessions/" + sessionId)
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"品牌海报\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("品牌海报"))
                .andExpect(jsonPath("$.revision").value(1));
    }

    @Test
    void switchingCurrentBumpsRevisionAndRecordsHistory() throws Exception {
        Cookie session = register();
        String first = upload(session, png(640, 480));
        String second = upload(session, png(800, 600));
        String sessionId = createSession(session, first, second);

        mvc.perform(patch("/api/sessions/" + sessionId)
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + second + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.current_asset_id").value(second))
                .andExpect(jsonPath("$.document.width").value(800))
                .andExpect(jsonPath("$.document.layers[0].asset_id").value(second))
                .andExpect(jsonPath("$.can_undo").value(true))
                .andExpect(jsonPath("$.can_redo").value(false))
                .andExpect(jsonPath("$.previous_document.width").value(640));

        mvc.perform(get("/api/sessions/" + sessionId + "/history").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].seq").value(2))
                .andExpect(jsonPath("$[0].action").value("switch_current"))
                .andExpect(jsonPath("$[0].params.before.document.width").value(640))
                .andExpect(jsonPath("$[0].result.document.width").value(800))
                .andExpect(jsonPath("$[1].seq").value(1))
                .andExpect(jsonPath("$[1].action").value("create_session"));
    }

    @Test
    void undoAndRedoRestoreCanvas() throws Exception {
        Cookie session = register();
        String first = upload(session, png(640, 480));
        String second = upload(session, png(800, 600));
        String sessionId = createSession(session, first, second);
        mvc.perform(patch("/api/sessions/" + sessionId)
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + second + "\"}"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/sessions/" + sessionId + "/undo").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current_asset_id").value(first))
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.document.width").value(640))
                .andExpect(jsonPath("$.can_undo").value(false))
                .andExpect(jsonPath("$.can_redo").value(true));

        mvc.perform(post("/api/sessions/" + sessionId + "/redo").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current_asset_id").value(second))
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.document.width").value(800))
                .andExpect(jsonPath("$.can_undo").value(true))
                .andExpect(jsonPath("$.can_redo").value(false));
    }

    @Test
    void newEditAfterUndoTruncatesRedoBranch() throws Exception {
        Cookie session = register();
        String first = upload(session, png(640, 480));
        String second = upload(session, png(800, 600));
        String sessionId = createSession(session, first, second);
        mvc.perform(patch("/api/sessions/" + sessionId)
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + second + "\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/sessions/" + sessionId + "/undo").cookie(session))
                .andExpect(status().isOk());

        mvc.perform(patch("/api/sessions/" + sessionId)
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + second + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.can_undo").value(true))
                .andExpect(jsonPath("$.can_redo").value(false));

        mvc.perform(get("/api/sessions/" + sessionId + "/history").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].seq").value(2));
    }

    @Test
    void undoAndRedoWithoutHistoryConflict() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(64, 64));
        String sessionId = createSession(session, assetId);

        mvc.perform(post("/api/sessions/" + sessionId + "/undo").cookie(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("没有可撤销的操作"));

        mvc.perform(post("/api/sessions/" + sessionId + "/redo").cookie(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("没有可重做的操作"));
    }

    @Test
    void keepsOnlyTwentyNewestHistoryEntries() throws Exception {
        Cookie session = register();
        String first = upload(session, png(64, 64));
        String second = upload(session, png(80, 80));
        String sessionId = createSession(session, first, second);

        String target = second;
        for (int i = 0; i < 22; i++) {
            mvc.perform(patch("/api/sessions/" + sessionId)
                            .cookie(session)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"current_asset_id\":\"" + target + "\"}"))
                    .andExpect(status().isOk());
            target = target.equals(second) ? first : second;
        }

        mvc.perform(get("/api/sessions/" + sessionId + "/history").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(20)))
                .andExpect(jsonPath("$[0].seq").value(23))
                .andExpect(jsonPath("$[19].seq").value(4));
    }

    private String createSession(Cookie session, String currentAssetId, String... extraAssetIds)
            throws Exception {
        StringBuilder ids = new StringBuilder();
        for (String id : extraAssetIds) {
            if (ids.length() > 0) {
                ids.append(',');
            }
            ids.append('"').append(id).append('"');
        }
        MvcResult created = mvc.perform(post("/api/sessions")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"current_asset_id":"%s","asset_ids":[%s]}
                                """.formatted(currentAssetId, ids)))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    }

    @Test
    void invokesLayerToolAndRecordsHistory() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(640, 480));
        String sessionId = createSession(session, assetId);

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tool":"move_layer","params":{"x":10,"y":20}}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.run.status").value("succeeded"))
                .andExpect(jsonPath("$.run.progress").value(100))
                .andExpect(jsonPath("$.session.revision").value(2))
                .andExpect(jsonPath("$.session.document.layers[0].transform.x").value(10))
                .andExpect(jsonPath("$.session.document.layers[0].transform.y").value(20))
                .andExpect(jsonPath("$.session.can_undo").value(true));

        mvc.perform(get("/api/sessions/" + sessionId + "/history").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].seq").value(2))
                .andExpect(jsonPath("$[0].action").value("move_layer"))
                .andExpect(jsonPath("$[0].result.document.layers[0].transform.x").value(10));

        mvc.perform(post("/api/sessions/" + sessionId + "/undo").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.document.layers[0].transform.x").value(0))
                .andExpect(jsonPath("$.revision").value(1));
    }

    @Test
    void cropsCanvasThroughSessionTool() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(640, 480));
        String sessionId = createSession(session, assetId);

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tool":"crop_canvas","params":{"rect":
                                  {"x":0.25,"y":0.25,"width":0.5,"height":0.5}}}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.session.document.width").value(320))
                .andExpect(jsonPath("$.session.document.height").value(240))
                .andExpect(jsonPath("$.session.document.layers[0].transform.x").value(-160))
                .andExpect(jsonPath("$.session.document.layers[0].transform.y").value(-120));
    }

    @Test
    void ignoresNullToolParams() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(640, 480));
        String sessionId = createSession(session, assetId);

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tool":"flip_layer","params":
                                  {"layer_id":null,"direction":"horizontal"}}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.session.document.layers[0].transform.scale_x").value(-1.0))
                .andExpect(jsonPath("$.session.can_undo").value(true));
    }

    @Test
    void rejectsParamsBySchemaBeforeCreatingRun() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(640, 480));
        String sessionId = createSession(session, assetId);

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tool\":\"flip_layer\",\"params\":{}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("缺少参数：方向"));

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tool\":\"flip_layer\",\"params\":{\"direction\":\"diagonal\"}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("参数「方向」只能取 horizontal、vertical"));

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.can_undo").value(false));
    }

    @Test
    void rejectsUnknownToolAndInvalidParams() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(640, 480));
        String sessionId = createSession(session, assetId);

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tool\":\"nope\",\"params\":{}}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("未知的工具：nope"));

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tool\":\"move_layer\",\"params\":{}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("需要坐标或位移"));

        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tool\":\"move_layer\",\"params\":{\"layer_id\":\"missing\",\"x\":1}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("图层不存在：missing"));
    }

    @Test
    void exportsCurrentCanvasAndManifest() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(640, 480));
        String sessionId = createSession(session, assetId);

        byte[] zip = export(session, sessionId, "{\"asset_ids\":[]}");
        Map<String, byte[]> entries = unzip(zip);

        assertThat(entries).containsKey("manifest.json");
        String manifest = new String(entries.get("manifest.json"), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(manifest).contains("\"title\"").contains("\"session_id\"").contains("\"items\"");
        String imageName = entries.keySet().stream()
                .filter(name -> name.startsWith("images/"))
                .findFirst()
                .orElseThrow();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(entries.get(imageName)));
        assertThat(image.getWidth()).isEqualTo(640);
        assertThat(image.getHeight()).isEqualTo(480);
    }

    @Test
    void exportsCanvasAfterCrop() throws Exception {
        Cookie session = register();
        String assetId = upload(session, png(640, 480));
        String sessionId = createSession(session, assetId);
        mvc.perform(post("/api/sessions/" + sessionId + "/tools")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tool":"crop_canvas","params":{"rect":
                                  {"x":0.25,"y":0.25,"width":0.5,"height":0.5}}}
                                """))
                .andExpect(status().isAccepted());

        Map<String, byte[]> entries = unzip(export(session, sessionId, "{\"asset_ids\":[]}"));
        String imageName = entries.keySet().stream()
                .filter(name -> name.startsWith("images/"))
                .findFirst()
                .orElseThrow();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(entries.get(imageName)));
        assertThat(image.getWidth()).isEqualTo(320);
        assertThat(image.getHeight()).isEqualTo(240);
    }

    @Test
    void exportsOnlyAssetsBelongingToSession() throws Exception {
        Cookie session = register();
        String first = upload(session, png(64, 64));
        String second = upload(session, png(80, 80));
        String sessionId = createSession(session, first);

        Map<String, byte[]> entries = unzip(export(session, sessionId, "{\"asset_ids\":[\"" + first + "\"]}"));
        assertThat(entries).containsKey("manifest.json");
        assertThat(entries.keySet().stream().filter(name -> name.startsWith("images/")))
                .hasSize(1);

        mvc.perform(post("/api/sessions/" + sessionId + "/exports")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"asset_ids\":[\"" + second + "\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("素材不在该会话中"));
    }

    private byte[] export(Cookie session, String sessionId, String body) throws Exception {
        MvcResult result = mvc.perform(post("/api/sessions/" + sessionId + "/exports")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Content-Type", "application/zip"))
                .andReturn();
        return result.getResponse().getContentAsByteArray();
    }

    private static Map<String, byte[]> unzip(byte[] data) throws Exception {
        Map<String, byte[]> entries = new java.util.LinkedHashMap<>();
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(
                new ByteArrayInputStream(data))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries.put(entry.getName(), zip.readAllBytes());
            }
        }
        return entries;
    }

    @Test
    void deletesSessionAndHidesItAfterwards() throws Exception {
        Cookie owner = register();
        Cookie other = register();
        String sessionId = createSession(owner, upload(owner, png(640, 480)));

        mvc.perform(delete("/api/sessions/" + sessionId).cookie(other))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/sessions/" + sessionId).cookie(owner))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/sessions/" + sessionId).cookie(owner))
                .andExpect(status().isNotFound());
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(post("/api/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/sessions"))
                .andExpect(status().isUnauthorized());
    }

    private String upload(Cookie session, byte[] data) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "source.png", "image/png", data);
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
    }

    private Cookie register() throws Exception {
        String username = "sess_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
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
