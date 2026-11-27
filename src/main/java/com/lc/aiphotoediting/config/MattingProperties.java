package com.lc.aiphotoediting.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Locale;

/**
 * 抠图配置：auto 有模型就用 U2Net（优先完整版，缺失时退回随仓库的轻量版），
 * corner 强制走本地边缘连通抠图。
 */
@ConfigurationProperties(prefix = "app.matting")
public record MattingProperties(String provider, String modelPath, String fallbackModelPath,
                                int threads) {

    public MattingProperties {
        provider = provider == null || provider.isBlank()
                ? "auto"
                : provider.strip().toLowerCase(Locale.ROOT);
        modelPath = modelPath == null || modelPath.isBlank()
                ? "models/u2net.onnx"
                : modelPath.strip();
        fallbackModelPath = fallbackModelPath == null ? "" : fallbackModelPath.strip();
        threads = Math.max(0, threads);
    }
}
