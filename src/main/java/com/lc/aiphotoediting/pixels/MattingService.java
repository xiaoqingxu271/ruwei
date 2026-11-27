package com.lc.aiphotoediting.pixels;

import com.lc.aiphotoediting.config.MattingProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 抠图入口：优先用 U2Net ONNX 模型，模型缺失或推理失败时退回
 * {@link ImagePixels#removeBackground}（边缘连通 + 四角兜底）。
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
            Path path = Path.of(properties.modelPath());
            if (!Files.isRegularFile(path)) {
                log.info("未找到 U2Net 模型 {}，使用本地边缘连通抠图", path.toAbsolutePath());
                return null;
            }
            try {
                model = U2NetMatte.load(path, properties.threads());
                log.info("U2Net 抠图已启用：{}", path.toAbsolutePath());
            } catch (Exception | LinkageError exception) {
                log.warn("U2Net 模型加载失败，使用本地边缘连通抠图", exception);
                model = null;
            }
            return model;
        }
    }

    @PreDestroy
    void close() {
        U2NetMatte matte = model;
        if (matte != null) {
            matte.close();
        }
    }
}
