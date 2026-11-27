package com.lc.aiphotoediting.event;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * 一次订阅一个 run 的 SSE。
 *
 * <p>这里用一个常驻的 {@code run:*} 模式监听 + 内存注册表，而不是为每个连接
 * add/remove 一个频道监听：Spring Data Redis 的共享订阅在频道被全部取消后会关闭底层
 * Subscription，之后再订阅同一连接会抛 {@code RedisInvalidSubscriptionException}，
 * 且该容器无法自行恢复。常驻模式订阅不会经历取消/重建，连接断开时由容器负责重连。
 */
@Service
public class RunEventStreamService implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(RunEventStreamService.class);

    private static final long TIMEOUT_MS = 10 * 60 * 1000L;
    private static final long HEARTBEAT_SECONDS = 15;
    private static final PatternTopic TOPIC = new PatternTopic("run:*");

    private final RedisMessageListenerContainer container;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, Set<Stream>> streams = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "run-sse-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    public RunEventStreamService(RedisMessageListenerContainer container, ObjectMapper objectMapper) {
        this.container = container;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    void subscribe() {
        container.addMessageListener(this, TOPIC);
    }

    @PreDestroy
    void shutdown() {
        streams.values().forEach(set -> set.forEach(Stream::close));
        streams.clear();
        scheduler.shutdownNow();
    }

    public SseEmitter open(UUID runId, Supplier<RunSnapshot> snapshotSupplier) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        Stream stream = new Stream(runId.toString(), emitter);
        streams.computeIfAbsent(stream.runId, key -> ConcurrentHashMap.newKeySet()).add(stream);

        emitter.onCompletion(stream::close);
        emitter.onTimeout(stream::close);
        emitter.onError(exception -> stream.close());

        RunSnapshot snapshot;
        try {
            snapshot = snapshotSupplier.get();
        } catch (RuntimeException exception) {
            stream.close();
            throw exception;
        }

        if (!stream.sendSnapshot(snapshot) || isTerminal(snapshot.status())) {
            stream.close();
            return emitter;
        }

        stream.startHeartbeat();
        return emitter;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        String runId = idOf(body);
        if (runId == null) {
            return;
        }
        Set<Stream> subscribers = streams.get(runId);
        if (subscribers == null) {
            return;
        }
        for (Stream stream : subscribers) {
            stream.onEvent(body);
        }
    }

    private String idOf(String body) {
        try {
            String id = objectMapper.readTree(body).path("id").asText(null);
            return id == null || id.isBlank() ? null : id;
        } catch (RuntimeException exception) {
            log.debug("忽略无法解析的任务事件", exception);
            return null;
        }
    }

    private static boolean isTerminal(String status) {
        return "succeeded".equals(status) || "failed".equals(status) || "canceled".equals(status);
    }

    private String statusOf(String body) {
        try {
            return objectMapper.readTree(body).path("status").asText(null);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private final class Stream {

        private final String runId;
        private final SseEmitter emitter;
        private final AtomicBoolean closed = new AtomicBoolean();
        private volatile ScheduledFuture<?> heartbeat;

        private Stream(String runId, SseEmitter emitter) {
            this.runId = runId;
            this.emitter = emitter;
        }

        private void onEvent(String body) {
            if (closed.get()) {
                return;
            }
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

        private void startHeartbeat() {
            heartbeat = scheduler.scheduleAtFixedRate(() -> {
                if (closed.get() || !ping()) {
                    close();
                }
            }, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
            if (closed.get()) {
                heartbeat.cancel(false);
            }
        }

        private void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            Set<Stream> subscribers = streams.get(runId);
            if (subscribers != null) {
                subscribers.remove(this);
                if (subscribers.isEmpty()) {
                    streams.remove(runId, subscribers);
                }
            }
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
