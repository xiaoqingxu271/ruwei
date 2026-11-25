package com.lc.aiphotoediting.event;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.listener.Topic;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * 一次订阅一个 run 的 SSE。
 * 先挂 Redis 监听再发快照，避免两步之间任务结束导致连接空等（与原项目一致）。
 */
@Service
public class RunEventStreamService {

    private static final Logger log = LoggerFactory.getLogger(RunEventStreamService.class);

    private static final long TIMEOUT_MS = 10 * 60 * 1000L;
    private static final long HEARTBEAT_SECONDS = 15;

    private final RedisMessageListenerContainer container;
    private final ObjectMapper objectMapper;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "run-sse-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    public RunEventStreamService(RedisMessageListenerContainer container, ObjectMapper objectMapper) {
        this.container = container;
        this.objectMapper = objectMapper;
    }

    public SseEmitter open(UUID runId, Supplier<RunSnapshot> snapshotSupplier) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        Subscription subscription = new Subscription(
                emitter, new ChannelTopic(RunEventPublisher.channel(runId)));

        container.addMessageListener(subscription, subscription.topic());
        emitter.onCompletion(subscription::close);
        emitter.onTimeout(subscription::close);
        emitter.onError(exception -> subscription.close());

        RunSnapshot snapshot;
        try {
            snapshot = snapshotSupplier.get();
        } catch (RuntimeException exception) {
            subscription.close();
            throw exception;
        }

        if (!subscription.sendSnapshot(snapshot) || isTerminal(snapshot.status())) {
            subscription.close();
            return emitter;
        }

        subscription.scheduleHeartbeat(scheduler.scheduleAtFixedRate(
                () -> {
                    if (!subscription.ping()) {
                        subscription.close();
                    }
                },
                HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS));
        return emitter;
    }

    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
    }

    private boolean isTerminal(String status) {
        return "succeeded".equals(status) || "failed".equals(status) || "canceled".equals(status);
    }

    private final class Subscription implements MessageListener {

        private final AtomicBoolean closed = new AtomicBoolean();
        private final SseEmitter emitter;
        private final Topic topic;
        private volatile ScheduledFuture<?> heartbeat;

        private Subscription(SseEmitter emitter, Topic topic) {
            this.emitter = emitter;
            this.topic = topic;
        }

        private Topic topic() {
            return topic;
        }

        @Override
        public void onMessage(Message message, byte[] pattern) {
            if (closed.get()) {
                return;
            }
            String body = new String(message.getBody(), StandardCharsets.UTF_8);
            if (!send(body)) {
                return;
            }
            String status = statusOf(body);
            if (status != null && isTerminal(status)) {
                close();
            }
        }

        private boolean sendSnapshot(RunSnapshot snapshot) {
            try {
                return send(objectMapper.writeValueAsString(snapshot));
            } catch (RuntimeException exception) {
                close();
                return false;
            }
        }

        private boolean send(String body) {
            try {
                emitter.send(body);
                return true;
            } catch (IOException | RuntimeException exception) {
                close();
                return false;
            }
        }

        private boolean ping() {
            try {
                emitter.send(SseEmitter.event().comment("ping"));
                return true;
            } catch (IOException | RuntimeException exception) {
                return false;
            }
        }

        private void scheduleHeartbeat(ScheduledFuture<?> future) {
            heartbeat = future;
            if (closed.get()) {
                future.cancel(false);
            }
        }

        private String statusOf(String body) {
            try {
                return objectMapper.readTree(body).path("status").asText(null);
            } catch (RuntimeException exception) {
                log.debug("忽略无法解析的任务事件", exception);
                return null;
            }
        }

        private void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            container.removeMessageListener(this, topic);
            if (heartbeat != null) {
                heartbeat.cancel(false);
            }
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
                // 客户端已断开时完成会抛异常，忽略即可
            }
        }
    }
}
