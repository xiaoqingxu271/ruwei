package com.lc.aiphotoediting.event;

import com.lc.aiphotoediting.run.ToolRun;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

/**
 * 把任务状态推到 Redis Pub/Sub，SSE 订阅方负责转发给浏览器。
 * 在事务提交后再发，避免订阅方读到尚未落库的中间状态。
 */
@Component
public class RunEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(RunEventPublisher.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RunEventPublisher(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public void publishAfterCommit(ToolRun run) {
        RunSnapshot snapshot = RunSnapshot.of(run);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish(snapshot);
                }
            });
            return;
        }
        publish(snapshot);
    }

    private void publish(RunSnapshot snapshot) {
        try {
            redis.convertAndSend(channel(UUID.fromString(snapshot.id())),
                    objectMapper.writeValueAsString(snapshot));
        } catch (RuntimeException exception) {
            // 推送失败不应让业务事务失败；客户端可重新订阅并从快照恢复
            log.warn("推送任务进度失败 run={}", snapshot.id(), exception);
        }
    }

    public static String channel(UUID runId) {
        return "run:" + runId;
    }
}
