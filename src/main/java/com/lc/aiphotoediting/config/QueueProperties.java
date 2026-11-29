package com.lc.aiphotoediting.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.queue")
public record QueueProperties(
        boolean enabled,
        boolean recoveryEnabled,
        String stream,
        String group,
        String consumer,
        long blockMs
) {

    public String resolvedStream() {
        return stream == null || stream.isBlank() ? "retouch:runs" : stream;
    }

    public String resolvedGroup() {
        return group == null || group.isBlank() ? "workers" : group;
    }

    public String resolvedConsumer() {
        return consumer == null || consumer.isBlank() ? "worker" : consumer;
    }

    public long resolvedBlockMs() {
        return blockMs > 0 ? blockMs : 2000;
    }
}
