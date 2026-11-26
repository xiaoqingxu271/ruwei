package com.lc.aiphotoediting.canvas;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.security.JwtService;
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
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 导出渲染与画布内容一致：缩放、旋转、翻转（负缩放）、透明度按图层参数生效，
 * 文字居中且 includeText=false 时不绘制。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CanvasRendererTest {

    private static final Color RED = new Color(200, 40, 40);
    private static final Color BLUE = new Color(40, 80, 200);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StorageService storage;

    @Autowired
    private CanvasRenderer renderer;

    @Autowired
    private JwtService jwt;

    @BeforeEach
    void requireStorage() {
        try {
            storage.ensureBucket();
        } catch (RuntimeException exception) {
            Assumptions.abort("MinIO 不可用，跳过画布渲染测试");
        }
    }

    @Test
    void drawsImageLayerAtPlacement() throws Exception {
        Registered user = register();
        UUID assetId = upload(user, leftRightShot());

        BufferedImage canvas = render(user, document(
                imageLayer(assetId, new Transform(40, 40, 1, 1, 0))));

        assertColor(canvas, 50, 50, RED);
        assertColor(canvas, 70, 50, BLUE);
        assertThat(alpha(canvas, 10, 10)).isZero();
    }

    @Test
    void scalesLayerAroundItsCenter() throws Exception {
        Registered user = register();
        UUID assetId = upload(user, leftRightShot());

        BufferedImage canvas = render(user, document(
                imageLayer(assetId, new Transform(40, 40, 2, 2, 0))));

        assertColor(canvas, 30, 60, RED);
        assertColor(canvas, 80, 60, BLUE);
        assertThat(alpha(canvas, 15, 60)).isZero();
    }

    @Test
    void rotatesLayerClockwise() throws Exception {
        Registered user = register();
        UUID assetId = upload(user, leftRightShot());

        BufferedImage canvas = render(user, document(
                imageLayer(assetId, new Transform(40, 40, 1, 1, 90))));

        assertColor(canvas, 60, 50, RED);
        assertColor(canvas, 60, 70, BLUE);
    }

    @Test
    void flipsLayerWithNegativeScale() throws Exception {
        Registered user = register();
        UUID assetId = upload(user, leftRightShot());

        BufferedImage canvas = render(user, document(
                imageLayer(assetId, new Transform(40, 40, -1, 1, 0))));

        assertColor(canvas, 70, 50, RED);
        assertColor(canvas, 50, 50, BLUE);
    }

    @Test
    void blendsLayerOpacityOverBackground() throws Exception {
        Registered user = register();
        UUID assetId = upload(user, leftRightShot());
        Layer layer = imageLayer(assetId, new Transform(40, 40, 1, 1, 0)).withOpacity(0.5);

        BufferedImage canvas = render(user, document(layer), Color.WHITE);

        int rgb = canvas.getRGB(50, 50);
        assertThat((double) ((rgb >> 16) & 0xFF)).isCloseTo(228, within(8.0));
        assertThat((double) ((rgb >> 8) & 0xFF)).isCloseTo(148, within(8.0));
        assertThat((double) (rgb & 0xFF)).isCloseTo(148, within(8.0));
    }

    @Test
    void centersTextAndSkipsItWhenExcluded() throws Exception {
        Registered user = register();
        Layer text = new Layer(
                UUID.randomUUID(), LayerKind.text, "标题", 80, 40, null,
                new Transform(20, 40, 1, 1, 0), 1.0, true, false,
                null, "AB", 28, "#000000");

        BufferedImage withText = render(user, document(text));
        int[] box = inkBounds(withText);
        assertThat(box).isNotNull();
        assertThat((box[0] + box[2]) / 2.0).isCloseTo(60.0, within(8.0));
        assertThat((box[1] + box[3]) / 2.0).isCloseTo(60.0, within(10.0));

        BufferedImage withoutText = render(user, document(text), null, false);
        assertThat(inkBounds(withoutText)).isNull();
    }

    private BufferedImage render(Registered user, LayerDocument document) throws Exception {
        return render(user, document, null, true);
    }

    private BufferedImage render(Registered user, LayerDocument document, Color background)
            throws Exception {
        return render(user, document, background, true);
    }

    private BufferedImage render(Registered user, LayerDocument document, Color background,
                                 boolean includeText) throws Exception {
        byte[] png = renderer.render(user.userId(), document, background, includeText);
        return ImageIO.read(new ByteArrayInputStream(png));
    }

    private static LayerDocument document(Layer layer) {
        return new LayerDocument(120, 120, List.of(layer));
    }

    private static Layer imageLayer(UUID assetId, Transform transform) {
        return new Layer(
                UUID.randomUUID(), LayerKind.image, "图片", 40, 40, assetId,
                transform, 1.0, true, false, null, null, null, null);
    }

    private static void assertColor(BufferedImage image, int x, int y, Color expected) {
        int rgb = image.getRGB(x, y);
        assertThat((double) ((rgb >> 16) & 0xFF)).as("red at %d,%d", x, y)
                .isCloseTo(expected.getRed(), within(12.0));
        assertThat((double) ((rgb >> 8) & 0xFF)).as("green at %d,%d", x, y)
                .isCloseTo(expected.getGreen(), within(12.0));
        assertThat((double) (rgb & 0xFF)).as("blue at %d,%d", x, y)
                .isCloseTo(expected.getBlue(), within(12.0));
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >>> 24;
    }

    /** 返回不透明像素的外接框 [left, top, right, bottom]，全透明时返回 null。 */
    private static int[] inkBounds(BufferedImage image) {
        int left = image.getWidth();
        int top = image.getHeight();
        int right = -1;
        int bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (alpha(image, x, y) > 0) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
        }
        return right < 0 ? null : new int[] {left, top, right, bottom};
    }

    private UUID upload(Registered user, byte[] data) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "source.png", "image/png", data);
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(user.cookie()))
                .andExpect(status().isCreated())
                .andReturn();
        String id = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
        return UUID.fromString(id);
    }

    private Registered register() throws Exception {
        String username = "render_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID userId = jwt.read(result.getResponse().getCookie("session").getValue()).orElseThrow();
        return new Registered(userId, result.getResponse().getCookie("session"));
    }

    private static byte[] leftRightShot() throws Exception {
        BufferedImage image = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(RED);
            graphics.fillRect(0, 0, 20, 40);
            graphics.setColor(BLUE);
            graphics.fillRect(20, 0, 20, 40);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private record Registered(UUID userId, Cookie cookie) {
    }
}
