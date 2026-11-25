package com.lc.aiphotoediting.asset;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.storage.StorageService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AssetControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StorageService storage;

    @BeforeEach
    void requireMinio() {
        try {
            storage.ensureBucket();
        } catch (RuntimeException exception) {
            Assumptions.abort("MinIO 不可用，跳过素材测试");
        }
    }

    @Test
    void uploadsPngThenListsAndReadsIt() throws Exception {
        Cookie session = register();
        byte[] png = png(64, 64, BufferedImage.TYPE_INT_ARGB);
        MockMultipartFile file = new MockMultipartFile("file", "product.png", "image/png", png);

        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("original"))
                .andExpect(jsonPath("$.source").value("upload"))
                .andExpect(jsonPath("$.image_format").value("PNG"))
                .andExpect(jsonPath("$.width").value(64))
                .andExpect(jsonPath("$.height").value(64))
                .andExpect(jsonPath("$.size_bytes").value(png.length))
                .andExpect(jsonPath("$.has_alpha").value(true))
                .andExpect(jsonPath("$.url").value(containsString("X-Amz-Signature")))
                .andReturn();

        String id = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/api/assets").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id));

        mvc.perform(get("/api/assets/" + id).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));

        mvc.perform(get("/api/assets/library").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("未归入会话"))
                .andExpect(jsonPath("$[0].cover.id").value(id));
    }

    @Test
    void rejectsNonImage() throws Exception {
        Cookie session = register();
        MockMultipartFile file = new MockMultipartFile(
                "file", "bad.png", "image/png", "not an image".getBytes(StandardCharsets.UTF_8));

        mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("文件已损坏或不是受支持的图片"));
    }

    @Test
    void requiresLogin() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "test.png", "image/png", png(64, 64, BufferedImage.TYPE_INT_ARGB));

        mvc.perform(multipart("/api/assets").file(file))
                .andExpect(status().isUnauthorized());
    }

    private Cookie register() throws Exception {
        String username = "asset_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return result.getResponse().getCookie("session");
    }

    private static byte[] png(int width, int height, int type) throws Exception {
        BufferedImage image = new BufferedImage(width, height, type);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
