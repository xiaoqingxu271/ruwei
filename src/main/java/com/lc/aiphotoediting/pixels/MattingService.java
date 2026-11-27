package com.lc.aiphotoediting.pixels;

import com.lc.aiphotoediting.config.MattingProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 抠图入口：优先用 U2Net ONNX 模型（完整版 → 随仓库的轻量版），
 * 模型缺失或推理失败时退回 {@link ImagePixels#removeBackground}（边缘连通 + 四角兜底）。
 * 模型只在首次使用时加载，避免拖慢启动。
 */
@Service
public class MattingService {

    private static final Logger log = LoggerFactory.getLogger(MattingService.class);

    private final MattingProperties properties;
    private final Object lock = new Object();

    private volatile U2NetMatte model;
    private volatile boolean resolved;

    public MattingService(MattingProperties properties) {
        this.properties = properties;
    }

    public byte[] removeBackground(byte[] data) {
        U2NetMatte matte = model();
        if (matte != null) {
            try {
                return matte.removeBackground(data);
            } catch (RuntimeException | LinkageError exception) {
                log.warn("U2Net 抠图失败，退回本地抠图：{}", exception.toString());
            }
        }
        return ImagePixels.removeBackground(data);
    }

    private U2NetMatte model() {
        if ("corner".equals(properties.provider())) {
            return null;
        }
        if (resolved) {
            return model;
        }
        synchronized (lock) {
            if (resolved) {
                return model;
            }
            resolved = true;
            for (Path path : candidates()) {
                if (!Files.isRegularFile(path)) {
                    log.info("未找到 U2Net 模型 {}", path.toAbsolutePath());
                    continue;
                }
                try {
                    model = U2NetMatte.load(path, properties.threads());
                    log.info("U2Net 抠图已启用：{}", path.toAbsolutePath());
                    return model;
                } catch (Exception | LinkageError exception) {
                    log.warn("U2Net 模型加载失败：{}", path.toAbsolutePath(), exception);
                    model = null;
                }
            }
            log.info("没有可用的 U2Net 模型，使用本地边缘连通抠图");
            return null;
        }
    }

    /** 配置的模型优先，其次是 fallback（默认随仓库的轻量版）；两者相同时只试一次。 */
    private List<Path> candidates() {
        Path configured = Path.of(properties.modelPath());
        if (properties.fallbackModelPath().isBlank()) {
            return List.of(configured);
        }
        Path fallback = Path.of(properties.fallbackModelPath());
        if (configured.toAbsolutePath().normalize()
                .equals(fallback.toAbsolutePath().normalize())) {
            return List.of(configured);
        }
        return List.of(configured, fallback);
    }

    @PreDestroy
    void close() {
        U2NetMatte matte = model;
        if (matte != null) {
            matte.close();
        }
    }
}
