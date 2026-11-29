package com.lc.aiphotoediting.config;

import com.lc.aiphotoediting.pixels.ImageBusyException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageWorkGuardTest {

    @Test
    void releasesThePermitAfterEachTask() {
        ImageWorkGuard guard = new ImageWorkGuard(1, Duration.ofSeconds(1));

        assertThat(guard.run(() -> "first")).isEqualTo("first");
        assertThat(guard.run(() -> "second")).isEqualTo("second");
    }

    @Test
    void releasesThePermitEvenWhenTheTaskFails() {
        ImageWorkGuard guard = new ImageWorkGuard(1, Duration.ofSeconds(1));

        assertThatThrownBy(() -> guard.run(() -> {
            throw new IllegalStateException("decode failed");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(guard.run(() -> "ok")).isEqualTo("ok");
    }

    @Test
    void rejectsWithABusyErrorWhenNoPermitIsAvailable() throws Exception {
        ImageWorkGuard guard = new ImageWorkGuard(1, Duration.ofMillis(50));
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread holder = Thread.ofVirtual().start(() -> guard.run(() -> {
            held.countDown();
            try {
                release.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            return null;
        }));
        assertThat(held.await(1, TimeUnit.SECONDS)).isTrue();

        try {
            assertThatThrownBy(() -> guard.run(() -> "blocked"))
                    .isInstanceOf(ImageBusyException.class)
                    .hasMessage("图片处理繁忙，请稍后重试");
        } finally {
            release.countDown();
            holder.join(2000);
        }
    }
}
