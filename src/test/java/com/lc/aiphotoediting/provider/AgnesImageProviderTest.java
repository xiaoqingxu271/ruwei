package com.lc.aiphotoediting.provider;

import com.lc.aiphotoediting.config.ImageProperties;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgnesImageProviderTest {

    private final AgnesImageProvider provider = new AgnesImageProvider(
            new ImageProperties.Agnes(
                    "https://example.test/v1", "test-key", "agnes-image-2.5-flash", "2K"),
            JsonMapper.builder().build());

    @Test
    void mapsDeliveryRatiosToClosestSupportedRatio() {
        assertThat(AgnesImageProvider.nearestRatio(1080, 1080)).isEqualTo("1:1");
        assertThat(AgnesImageProvider.nearestRatio(1080, 1350)).isEqualTo("3:4");
        assertThat(AgnesImageProvider.nearestRatio(1080, 1440)).isEqualTo("3:4");
        assertThat(AgnesImageProvider.nearestRatio(1080, 1920)).isEqualTo("9:16");
        assertThat(AgnesImageProvider.nearestRatio(1920, 1080)).isEqualTo("16:9");
        assertThat(AgnesImageProvider.nearestRatio(0, 0)).isEqualTo("1:1");
    }

    @Test
    void buildsGenerationPayloadWithNegativePrompt() {
        Map<String, Object> body = provider.baseBody("白色陶瓷杯", "文字水印", 1080, 1350);

        assertThat(body).containsEntry("model", "agnes-image-2.5-flash");
        assertThat(body).containsEntry("size", "2K");
        assertThat(body).containsEntry("ratio", "3:4");
        assertThat(body.get("prompt").toString())
                .startsWith("白色陶瓷杯")
                .contains("避免出现：文字水印");
    }

    @Test
    void normalizesModelOutputToDeliverySize() throws Exception {
        byte[] source = png(1728, 2304);

        byte[] result = ImageOps.normalize(source, 1080, 1350);

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(result));
        assertThat(image.getWidth()).isEqualTo(1080);
        assertThat(image.getHeight()).isEqualTo(1350);
    }

    @Test
    void upscalesLocallyWithoutCallingModel() throws Exception {
        List<Integer> percent = new ArrayList<>();
        byte[] result = provider.upscale(png(80, 60), 2, (value, stage) -> percent.add(value));

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(result));
        assertThat(image.getWidth()).isEqualTo(160);
        assertThat(image.getHeight()).isEqualTo(120);
        assertThat(percent).containsExactly(40, 90);
    }

    @Test
    void rejectsMissingApiKey() {
        assertThatThrownBy(() -> new AgnesImageProvider(
                new ImageProperties.Agnes("https://example.test/v1", " ", "m", "2K"),
                JsonMapper.builder().build()))
                .isInstanceOf(ProviderException.class)
                .hasMessage("未配置 app.image.agnes.api-key");
    }

    @Test
    void clipsErrorBody() {
        assertThat(AgnesImageProvider.snippet("a".repeat(500))).hasSize(201);
        assertThat(AgnesImageProvider.snippet(" ")).isEqualTo("无响应内容");
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
