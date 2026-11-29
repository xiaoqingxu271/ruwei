package com.lc.aiphotoediting.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QueuePropertiesTest {

    @Test
    void keepsExplicitConsumer() {
        assertThat(properties("  my-worker  ").resolvedConsumer()).isEqualTo("my-worker");
    }

    @Test
    void generatesUniqueConsumerFromHostAndProcessWhenBlank() {
        String consumer = properties(" ").resolvedConsumer();

        assertThat(consumer)
                .startsWith("worker-")
                .endsWith("-" + ProcessHandle.current().pid())
                .doesNotContain(" ");

        // 同进程内重复解析必须稳定，否则每次拉取都会换消费者名
        assertThat(properties(null).resolvedConsumer()).isEqualTo(consumer);
    }

    private static QueueProperties properties(String consumer) {
        return new QueueProperties(true, true, "runs", "workers", consumer, 2000, 10_000);
    }
}
