package com.lc.aiphotoediting.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;

@ConfigurationProperties(prefix = "app.queue")
public record QueueProperties(
        boolean enabled,
        boolean recoveryEnabled,
        String stream,
        String group,
        String consumer,
        long blockMs,
        long maxLength
) {

    public QueueProperties {
        consumer = normalizeConsumer(consumer);
    }

    public String resolvedStream() {
        return stream == null || stream.isBlank() ? "retouch:runs" : stream;
    }

    public String resolvedGroup() {
        return group == null || group.isBlank() ? "workers" : group;
    }

    public String resolvedConsumer() {
        return consumer;
    }

    public long resolvedBlockMs() {
        return blockMs > 0 ? blockMs : 2000;
    }

    /**
     * 流的近似上限：消息只携带 run_id，但长期不裁剪会让 Redis 内存无界增长。
     */
    public long resolvedMaxLength() {
        return maxLength > 0 ? maxLength : 10_000;
    }

    /**
     * 未显式配置时按 hostname + pid 生成消费者名：容器/机器的 hostname 不同，
     * 同一台机器上多进程再靠 pid 区分。Redis 里残留的旧消费者 pending 消息
     * 由 RunWorker 的 XCLAIM 在 60 秒后认领，因此进程重启换名不会丢任务。
     */
    private static String normalizeConsumer(String configured) {
        if (configured != null && !configured.isBlank()) {
            return configured.strip();
        }
        return "worker-" + hostName() + "-" + ProcessHandle.current().pid();
    }

    private static String hostName() {
        String host = System.getenv("HOSTNAME");
        if (host == null || host.isBlank()) {
            host = System.getenv("COMPUTERNAME");
        }
        if (host == null || host.isBlank()) {
            try {
                host = InetAddress.getLocalHost().getHostName();
            } catch (UnknownHostException exception) {
                host = "local";
            }
        }
        String clean = host.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "-");
        return clean.length() > 40 ? clean.substring(0, 40) : clean;
    }
}
