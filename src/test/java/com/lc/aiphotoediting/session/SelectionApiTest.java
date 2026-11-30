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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SelectionApiTest {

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
            Assumptions.abort("MinIO 或 Redis 不可用，跳过选区测试");
        }
    }

    @Test
    void pointSelectionRoundTripsAndClears() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        String created = select(session, sessionId,
                "{\"revision\":1,\"points\":[{\"x\":0.5,\"y\":0.5}]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.mask.kind").value("mask"))
                .andExpect(jsonPath("$.mask.width").value(64))
                .andExpect(jsonPath("$.mask.height").value(48))
                .andExpect(jsonPath("$.mask.url").isNotEmpty())
                .andExpect(jsonPath("$.markers", hasSize(1)))
                .andExpect(jsonPath("$.markers[0].index").value(1))
                .andExpect(jsonPath("$.markers[0].x").value(0.5))
                .andReturn().getResponse().getContentAsString();
        String maskId = JsonPath.read(created, "$.mask.id");

        mvc.perform(get("/api/sessions/" + sessionId + "/selection").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mask.id").value(maskId));

        mvc.perform(delete("/api/sessions/" + sessionId + "/selection").cookie(session))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/sessions/" + sessionId + "/selection").cookie(session))
                .andExpect(status().isNoContent());
    }

    @Test
    void appendAddsMarkerAndKeepsPreviousMask() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        String first = select(session, sessionId,
                "{\"revision\":1,\"points\":[{\"x\":0.4,\"y\":0.4}]}")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String firstMask = JsonPath.read(first, "$.mask.id");

        String second = select(session, sessionId,
                "{\"revision\":1,\"points\":[{\"x\":0.6,\"y\":0.6}],\"append\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.markers", hasSize(2)))
                .andExpect(jsonPath("$.markers[1].index").value(2))
                .andExpect(jsonPath("$.mask.id").value(not(firstMask)))
                .andReturn().getResponse().getContentAsString();

        assertThat((String) JsonPath.read(second, "$.mask.id")).isNotBlank();
    }

    @Test
    void strokeSelectionCreatesMaskWithoutMarkers() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        select(session, sessionId, """
                {"revision":1,"radius":0.03,"strokes":[[
                  {"x":0.2,"y":0.2},{"x":0.8,"y":0.2},
                  {"x":0.8,"y":0.8},{"x":0.2,"y":0.8}]]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.markers", hasSize(0)))
                .andExpect(jsonPath("$.mask.kind").value("mask"));
    }

    @Test
    void prepareReturnsNoContent() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        mvc.perform(post("/api/sessions/" + sessionId + "/selection/prepare").cookie(session))
                .andExpect(status().isNoContent());
    }

    @Test
    void rejectsStaleRevision() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        select(session, sessionId, "{\"revision\":99,\"points\":[{\"x\":0.5,\"y\":0.5}]}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("画布已更新，请重新选择"));
    }

    @Test
    void rejectsEmptySelectionAndBadCoordinates() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        select(session, sessionId, "{\"revision\":1}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("请点选或涂抹选区"));

        select(session, sessionId, "{\"revision\":1,\"points\":[{\"x\":1.4,\"y\":0.5}]}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("坐标")));
    }

    @Test
    void requiresSessionOwnership() throws Exception {
        Cookie owner = register();
        Cookie stranger = register();
        String sessionId = newSession(owner);

        select(stranger, UUID.fromString(sessionId).toString(),
                "{\"revision\":1,\"points\":[{\"x\":0.5,\"y\":0.5}]}")
                .andExpect(status().isNotFound());
    }

    private org.springframework.test.web.servlet.ResultActions select(
            Cookie session, String sessionId, String body) throws Exception {
        return mvc.perform(post("/api/sessions/" + sessionId + "/selection")
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String newSession(Cookie session) throws Exception {
        String assetId = upload(session);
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

    private Cookie register() throws Exception {
        String username = "sel_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return result.getResponse().getCookie("session");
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
}
