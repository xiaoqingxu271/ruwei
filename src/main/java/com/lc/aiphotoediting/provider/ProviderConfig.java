package com.lc.aiphotoediting.provider;

import com.lc.aiphotoediting.config.ImageProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Locale;

/**
 * 按 {@code app.image.provider} 选择实现。新增平台只需在此登记，调用方无需改动。
 */
@Configuration(proxyBeanMethods = false)
public class ProviderConfig {

    private static final Logger log = LoggerFactory.getLogger(ProviderConfig.class);

    @Bean
    public ImageProvider imageProvider(ImageProperties properties, ObjectMapper objectMapper) {
        String name = properties.provider() == null
                ? "mock"
                : properties.provider().strip().toLowerCase(Locale.ROOT);

        if ("agnes".equals(name)) {
            ImageProperties.Agnes agnes = properties.agnes();
            if (agnes == null || agnes.apiKey() == null || agnes.apiKey().isBlank()) {
                log.warn("未配置 app.image.agnes.api-key，暂用 MockImageProvider");
                return mockProvider(properties);
            }
            log.info("图片模型使用 Agnes：model={} size={}", agnes.model(), agnes.size());
            return new AgnesImageProvider(agnes, objectMapper);
        }

        if ("mock".equals(name)) {
            return mockProvider(properties);
        }

        throw new ProviderException("未知的 IMAGE_PROVIDER：" + name);
    }

    private static MockImageProvider mockProvider(ImageProperties properties) {
        long delayMs = properties.mock() == null ? 400 : properties.mock().stepDelayMs();
        return new MockImageProvider(Duration.ofMillis(Math.max(0, delayMs)));
    }
}
