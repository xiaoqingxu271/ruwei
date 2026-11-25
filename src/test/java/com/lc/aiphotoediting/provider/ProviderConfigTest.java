package com.lc.aiphotoediting.provider;

import com.lc.aiphotoediting.config.ImageProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderConfigTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(ObjectMapper.class, () -> objectMapper)
            .withUserConfiguration(ProviderConfig.class);

    @Test
    void createsMockProviderFromConfiguration() {
        runner.withBean(ImageProperties.class,
                        () -> new ImageProperties("mock", new ImageProperties.Mock(0), null))
                .run(context -> {
                    assertThat(context.getStartupFailure()).isNull();
                    assertThat(context.getBean(ImageProvider.class))
                            .isInstanceOf(MockImageProvider.class)
                            .extracting(ImageProvider::name)
                            .isEqualTo("mock");
                });
    }

    @Test
    void createsAgnesProviderWhenKeyPresent() {
        runner.withBean(ImageProperties.class, () -> new ImageProperties("agnes",
                        new ImageProperties.Mock(0),
                        new ImageProperties.Agnes(
                                "https://example.test/v1", "test-key", "agnes-image-2.5-flash", "2K")))
                .run(context -> {
                    assertThat(context.getStartupFailure()).isNull();
                    assertThat(context.getBean(ImageProvider.class))
                            .isInstanceOf(AgnesImageProvider.class)
                            .extracting(ImageProvider::name)
                            .isEqualTo("agnes");
                });
    }

    @Test
    void fallsBackToMockWhenAgnesKeyMissing() {
        runner.withBean(ImageProperties.class, () -> new ImageProperties("agnes",
                        new ImageProperties.Mock(0),
                        new ImageProperties.Agnes("https://example.test/v1", "", "m", "2K")))
                .run(context -> {
                    assertThat(context.getStartupFailure()).isNull();
                    assertThat(context.getBean(ImageProvider.class)).isInstanceOf(MockImageProvider.class);
                });
    }

    @Test
    void failsFastOnUnknownProvider() {
        runner.withBean(ImageProperties.class,
                        () -> new ImageProperties("dashscope", null, null))
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseMessage("未知的 IMAGE_PROVIDER：dashscope"));
    }
}
