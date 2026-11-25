package com.lc.aiphotoediting.provider;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MockImageProviderTest {

    private final MockImageProvider provider = new MockImageProvider(Duration.ZERO);

    @Test
    void generateIsDeterministicAndReportsProgress() throws Exception {
        GenerateRequest request = GenerateRequest.of("一只坐在窗边的猫", 320, 240, 2);
        List<Integer> percent = new ArrayList<>();
        List<String> stages = new ArrayList<>();

        List<byte[]> first = provider.generate(request, (value, stage) -> {
            percent.add(value);
            stages.add(stage);
        });
        List<byte[]> second = provider.generate(request, null);

        assertThat(first).hasSize(2);
        assertThat(first.get(0)).isEqualTo(second.get(0));
        assertThat(first.get(1)).isEqualTo(second.get(1));
        assertThat(first.get(0)).isNotEqualTo(first.get(1));
        assertThat(percent).containsExactly(50, 100);
        assertThat(stages).containsExactly("生成第 1 / 2 张", "生成第 2 / 2 张");

        BufferedImage image = decode(first.get(0));
        assertThat(image.getWidth()).isEqualTo(320);
        assertThat(image.getHeight()).isEqualTo(240);
    }

    @Test
    void differentPromptsProduceDifferentImages() throws Exception {
        List<byte[]> cat = provider.generate(GenerateRequest.of("一只猫", 128, 128, 1), null);
        List<byte[]> dog = provider.generate(GenerateRequest.of("一只狗", 128, 128, 1), null);

        assertThat(cat.get(0)).isNotEqualTo(dog.get(0));
    }

    @Test
    void editResizesCanvasAndReportsProgress() throws Exception {
        byte[] source = sourceImage(200, 150);
        EditRequest request = new EditRequest("换成海边背景", source, 1, 300, 300, null);
        List<Integer> percent = new ArrayList<>();

        List<byte[]> images = provider.edit(request, (value, stage) -> percent.add(value));

        assertThat(images).hasSize(1);
        assertThat(percent).containsExactly(100);

        BufferedImage image = decode(images.get(0));
        assertThat(image.getWidth()).isEqualTo(300);
        assertThat(image.getHeight()).isEqualTo(300);
        assertThat(image.getColorModel().hasAlpha()).isTrue();
    }

    @Test
    void editKeepsSourceSizeWhenNoCanvasGiven() throws Exception {
        byte[] source = sourceImage(200, 150);

        List<byte[]> images = provider.edit(EditRequest.of("调亮一点", source), null);

        BufferedImage image = decode(images.get(0));
        assertThat(image.getWidth()).isEqualTo(200);
        assertThat(image.getHeight()).isEqualTo(150);
    }

    @Test
    void upscaleDoublesSize() throws Exception {
        List<Integer> percent = new ArrayList<>();
        List<String> stages = new ArrayList<>();

        byte[] result = provider.upscale(sourceImage(80, 60), 2, (value, stage) -> {
            percent.add(value);
            stages.add(stage);
        });

        BufferedImage image = decode(result);
        assertThat(image.getWidth()).isEqualTo(160);
        assertThat(image.getHeight()).isEqualTo(120);
        assertThat(percent).containsExactly(40, 90);
        assertThat(stages).containsExactly("放大画幅", "保存结果");
    }

    @Test
    void rejectsInvalidUpscale() {
        assertThatThrownBy(() -> provider.upscale(sourceImage(80, 60), 0, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("放大倍数需在 1–8 之间");
    }

    @Test
    void rejectsUnreadableSource() {
        EditRequest request = new EditRequest("改一下", "not an image".getBytes(), 1, null, null, null);

        assertThatThrownBy(() -> provider.edit(request, null))
                .isInstanceOf(ProviderException.class)
                .hasMessage("无法读取原始图片");
    }

    @Test
    void validatesRequestArguments() {
        assertThatThrownBy(() -> GenerateRequest.of("  ", 128, 128, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("提示词不能为空");
        assertThatThrownBy(() -> GenerateRequest.of("猫", 128, 128, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("单次生成数量需在 1–8 之间");
    }

    private static BufferedImage decode(byte[] data) throws Exception {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
        assertThat(image).isNotNull();
        return image;
    }

    private static byte[] sourceImage(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
