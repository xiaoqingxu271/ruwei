package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.dto.MessageIn;
import com.lc.aiphotoediting.agent.dto.TurnOut;
import com.lc.aiphotoediting.auth.User;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 把一轮对话的规划过程变成 SSE：阶段、模型输出、已识别的步骤，
 * 最后一条事件是完整的 TurnOut。
 *
 * <p>规划本身是阻塞调用，放在独立线程池执行；事件直接写当前 emitter，
 * 不经过 Redis——浏览器断开只会让事件丢失，计划仍会落库。</p>
 */
@Service
public class AgentStreamService {

    private static final Logger log = LoggerFactory.getLogger(AgentStreamService.class);

    // 覆盖「流式请求 60s + 回退普通请求 60s」的最坏情况
    private static final long TIMEOUT_MS = 3 * 60 * 1000L;
    private static final long HEARTBEAT_SECONDS = 15;

    private final AgentService agent;
    private final ObjectMapper objectMapper;
    private final TaskExecutor executor;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "agent-sse-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    public AgentStreamService(AgentService agent, ObjectMapper objectMapper,
                              @Qualifier("agentStreamExecutor") TaskExecutor executor) {
        this.agent = agent;
        this.objectMapper = objectMapper;
        this.executor = executor;
    }

    public SseEmitter stream(User user, UUID sessionId, MessageIn input) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        Stream stream = new Stream(emitter);

        ScheduledFuture<?> heartbeat = scheduler.scheduleAtFixedRate(
                () -> {
                    if (!stream.ping()) {
                        stream.close();
                    }
                },
                HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
        stream.attachHeartbeat(heartbeat);
        emitter.onCompletion(stream::close);
        emitter.onTimeout(stream::close);
        emitter.onError(exception -> stream.close());

        try {
            executor.execute(() -> {
                try {
                    TurnOut turn = agent.send(user.getId(), sessionId, input, stream);
                    stream.send("turn", turn);
                } catch (RuntimeException exception) {
                    log.warn("流式规划失败 session={}", sessionId, exception);
                    stream.send("error", Map.of("message", messageOf(exception)));
                } finally {
                    stream.close();
                }
            });
        } catch (TaskRejectedException exception) {
            stream.send("error", Map.of("message", "当前请求过多，请稍后重试"));
            stream.close();
        }
        return emitter;
    }

    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
    }

    private static String messageOf(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? "处理失败，请稍后重试" : message;
    }

    private final class Stream implements PlanListener {

        private final AtomicBoolean closed = new AtomicBoolean();
        private final SseEmitter emitter;
        private volatile ScheduledFuture<?> heartbeat;

        private Stream(SseEmitter emitter) {
            this.emitter = emitter;
        }

        @Override
        public void phase(String text) {
            send("phase", Map.of("text", text));
        }

        @Override
        public void thinking(String delta) {
            if (delta != null && !delta.isEmpty()) {
                send("thinking", Map.of("text", delta));
            }
        }

        @Override
        public void step(String tool, String label) {
            send("step", Map.of("tool", tool, "label", label));
        }

        private boolean send(String name, Object payload) {
            if (closed.get()) {
                return false;
            }
            try {
                emitter.send(SseEmitter.event()
                        .name(name)
                        .data(objectMapper.writeValueAsString(payload)));
                return true;
            } catch (IOException | RuntimeException exception) {
                close();
                return false;
            }
        }

        private boolean ping() {
            if (closed.get()) {
                return false;
            }
            try {
                emitter.send(SseEmitter.event().comment("ping"));
                return true;
            } catch (IOException | RuntimeException exception) {
                return false;
            }
        }

        private void attachHeartbeat(ScheduledFuture<?> future) {
            heartbeat = future;
            if (closed.get()) {
                future.cancel(false);
            }
        }

        private void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            ScheduledFuture<?> beat = heartbeat;
            if (beat != null) {
                beat.cancel(false);
            }
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
                // 客户端已断开时完成会抛异常，忽略即可
            }
        }
    }
}
