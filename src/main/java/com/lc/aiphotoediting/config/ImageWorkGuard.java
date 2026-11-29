package com.lc.aiphotoediting.config;

import com.lc.aiphotoediting.pixels.ImageBusyException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 限制同时进行的解码与画布合成。一张 5000 万像素的图解码后约 200 MB，
 * 若上传与导出并发无上限，几个请求就能把容器内存打满。
 *
 * <p>请求线程是虚拟线程，排队等待代价很小；等不到配额时返回 503，
 * 让客户端稍后重试，而不是继续堆积内存。</p>
 */
@Component
public class ImageWorkGuard {

    private static final int DEFAULT_PERMITS = 4;
    private static final Duration DEFAULT_WAIT = Duration.ofSeconds(30);

    private final Semaphore permits;
    private final Duration wait;

    public ImageWorkGuard() {
        this(DEFAULT_PERMITS, DEFAULT_WAIT);
    }

    ImageWorkGuard(int permits, Duration wait) {
        this.permits = new Semaphore(permits);
        this.wait = wait;
    }

    public <T> T run(Supplier<T> work) {
        boolean acquired;
        try {
            acquired = permits.tryAcquire(wait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ImageBusyException("图片处理繁忙，请稍后重试");
        }
        if (!acquired) {
            throw new ImageBusyException("图片处理繁忙，请稍后重试");
        }
        try {
            return work.get();
        } finally {
            permits.release();
        }
    }
}
