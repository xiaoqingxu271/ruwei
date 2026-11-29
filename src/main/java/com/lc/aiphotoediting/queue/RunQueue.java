package com.lc.aiphotoediting.queue;

import com.lc.aiphotoediting.config.QueueProperties;
import com.lc.aiphotoediting.run.RunMetrics;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Redis Streams 投递入口。run id 同时作为消息体，消费前按库里的状态做幂等。
 */
@Component
public class RunQueue {

    private final StringRedisTemplate redis;
    private final QueueProperties properties;
    private final RunMetrics metrics;

    public RunQueue(StringRedisTemplate redis, QueueProperties properties, RunMetrics metrics) {
        this.redis = redis;
        this.properties = properties;
        this.metrics = metrics;
    }

    public void enqueue(UUID runId) {
        try {
            redis.opsForStream().add(
                    properties.resolvedStream(),
                    Map.of("run_id", runId.toString()),
                    XAddOptions.maxlen(properties.resolvedMaxLength())
                            .approximateTrimming(true));
            metrics.enqueued();
        } catch (RuntimeException exception) {
            metrics.enqueueFailed();
            throw new QueueException("任务队列不可用，请稍后重试", exception);
        }
    }
}
