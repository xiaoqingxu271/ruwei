package com.lc.aiphotoediting.batch;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.storage.StorageException;
import com.lc.aiphotoediting.storage.StorageService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 批量接口端到端：存储换成内存实现，MySQL、Redis、队列与 worker 都是真实的，
 * 因此可以在没有 MinIO 的机器上验证完整链路。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BatchApiTest {

    @TestConfiguration
    static class InMemoryStorageConfig {

        @Bean
        @Primary
        StorageService inMemoryStorage() {
            return new InMemoryStorage();
        }
    }

    static final class InMemoryStorage implements StorageService {

        private final Map<String, byte[]> objects = new ConcurrentHashMap<>();

        @Override
        public void ensureBucket() {
        }

        @Override
        public void put(String key, InputStream data, long size, String contentType) {
            try {
                objects.put(key, data.readAllBytes());
            } catch (IOException exception) {
                throw new StorageException("写入失败", exception);
            }
        }

        @Override
        public InputStream get(String key) {
            byte[] data = objects.get(key);
            if (data == null) {
                throw new StorageException("对象不存在：" + key, null);
            }
            return new ByteArrayInputStream(data);
        }

        @Override
        public void delete(String key) {
            objects.remove(key);
        }

        @Override
        public String signedUrl(String key) {
            return "mem://" + key;
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void requireInfrastructure() {
        try (var connection = redis.getConnectionFactory().getConnection()) {
            connection.ping();
        } catch (RuntimeException exception) {
            org.junit.jupiter.api.Assumptions.abort("Redis 不可用，跳过批量接口测试");
        }
    }

    @Test
    void protectsBatchHistoryWhenSourceAssetIsDeleted() {
        String rule = jdbc.queryForObject("""
                SELECT DELETE_RULE FROM information_schema.REFERENTIAL_CONSTRAINTS
                WHERE CONSTRAINT_SCHEMA = DATABASE()
                  AND CONSTRAINT_NAME = 'fk_batch_items_asset'
                """, String.class);
        assertThat(rule).isEqualTo("RESTRICT");
    }

    @Test
    void processesImagesAndExposesBatchDetail() throws Exception {
        Cookie session = register();
        String first = upload(session, png(64, 64));
        String second = upload(session, png(48, 32));

        MvcResult created = mvc.perform(post("/api/batches")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "asset_ids": ["%s", "%s"],
                                  "operations": [
                                    {"tool": "remove_background", "params": {}},
                                    {"tool": "upscale_image", "params": {"scale": 2}}
                                  ],
                                  "formats": ["png", "jpg"]
                                }
                                """.formatted(first, second)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("queued"))
                .andReturn();
        String runId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        waitForTerminal(runId, session);

        mvc.perform(get("/api/batches/" + runId).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.run.id").value(runId))
                .andExpect(jsonPath("$.run.tool").value("batch_process"))
                .andExpect(jsonPath("$.run.status").value("succeeded"))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].source.id").value(first))
                .andExpect(jsonPath("$.items[0].status").value("succeeded"))
                .andExpect(jsonPath("$.items[0].outputs", hasSize(2)))
                .andExpect(jsonPath("$.items[0].outputs[0].kind").value("export"))
                .andExpect(jsonPath("$.items[0].outputs[0].source").value("tool"))
                .andExpect(jsonPath("$.items[0].outputs[0].url").value(startsWith("mem://")))
                .andExpect(jsonPath("$.items[0].outputs[0].width").value(128))
                .andExpect(jsonPath("$.items[0].outputs[0].height").value(128))
                .andExpect(jsonPath("$.items[1].status").value("succeeded"));

        mvc.perform(get("/api/batches").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].run.id").value(runId))
                .andExpect(jsonPath("$[0].items", hasSize(2)));

        mvc.perform(get("/api/batches/" + runId + "/export/preflight").cookie(session))
                .andExpect(status().isNoContent());

        MvcResult archive = mvc.perform(get("/api/batches/" + runId + "/export").cookie(session))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("application/zip")))
                .andExpect(header().string("Content-Disposition",
                        containsString("filename*=UTF-8''batch-")))
                .andReturn();
        Map<String, byte[]> entries = unzip(archive.getResponse().getContentAsByteArray());
        assertThat(entries).hasSize(5);
        assertThat(entries).containsKey("manifest.json");
        assertThat(new String(entries.get("manifest.json"), java.nio.charset.StandardCharsets.UTF_8))
                .contains(runId.toString())
                .contains("\"status\":\"succeeded\"");
    }

    @Test
    void rejectsOperationsOutsideTheWhitelist() throws Exception {
        Cookie session = register();
        String asset = upload(session, png(32, 32));

        mvc.perform(post("/api/batches")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"asset_ids":["%s"],
                                 "operations":[{"tool":"split_layers","params":{}}],
                                 "formats":["png"]}
                                """.formatted(asset)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("不支持")));
    }

    @Test
    void hidesOtherUsersBatchesAndAssets() throws Exception {
        Cookie owner = register();
        Cookie other = register();
        String asset = upload(owner, png(32, 32));

        mvc.perform(post("/api/batches")
                        .cookie(other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"asset_ids":["%s"],
                                 "operations":[{"tool":"remove_background","params":{}}],
                                 "formats":["png"]}
                                """.formatted(asset)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("图片不存在"));

        MvcResult created = mvc.perform(post("/api/batches")
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"asset_ids":["%s"],
                                 "operations":[{"tool":"remove_background","params":{}}],
                                 "formats":["png"]}
                                """.formatted(asset)))
                .andExpect(status().isCreated())
                .andReturn();
        String runId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/api/batches/" + runId).cookie(other))
                .andExpect(status().isNotFound());
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(post("/api/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/batches"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/batches/" + UUID.randomUUID() + "/export/preflight"))
                .andExpect(status().isUnauthorized());
    }

    private static Map<String, byte[]> unzip(byte[] data) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries.put(entry.getName(), zip.readAllBytes());
            }
        }
        return entries;
    }

    private void waitForTerminal(String runId, Cookie session) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            MvcResult result = mvc.perform(get("/api/batches/" + runId).cookie(session))
                    .andExpect(status().isOk())
                    .andReturn();
            String status = JsonPath.read(result.getResponse().getContentAsString(), "$.run.status");
            if ("succeeded".equals(status) || "failed".equals(status) || "canceled".equals(status)) {
                return;
            }
            Thread.sleep(100);
        }
        fail("批量任务未在 20 秒内结束：" + runId);
    }

    private String upload(Cookie session, byte[] data) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "source.png", "image/png", data);
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
    }

    private Cookie register() throws Exception {
        String username = "batch_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return result.getResponse().getCookie("session");
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setColor(new Color(120, 60, 40));
            graphics.fillRect(width / 4, height / 4, width / 2, height / 2);
        } finally {
            graphics.dispose();
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
