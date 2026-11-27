package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.config.AgentProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import tools.jackson.databind.ObjectMapper;

import java.util.Locale;

/**
 * 按 {@code app.agent.provider} 选择规划器。未配置 Key 时回退 Mock，保证本地与 CI 可跑。
 */
@Configuration(proxyBeanMethods = false)
public class AgentConfig {

    private static final Logger log = LoggerFactory.getLogger(AgentConfig.class);

    @Bean
    public Planner planner(AgentProperties properties, ToolRegistry registry,
                           ObjectMapper objectMapper) {
        String name = properties.provider() == null
                ? "mock"
                : properties.provider().strip().toLowerCase(Locale.ROOT);

        if ("openai".equals(name)) {
            AgentProperties.OpenAi openai = properties.openai();
            if (openai == null || openai.apiKey() == null || openai.apiKey().isBlank()) {
                log.warn("未配置 app.agent.openai.api-key，暂用 MockPlanner");
                return new MockPlanner();
            }
            log.info("Agent 规划模型使用 OpenAI 兼容端点：model={}", openai.model());
            return new OpenAiPlanner(openai, objectMapper, registry);
        }

        if ("mock".equals(name)) {
            return new MockPlanner();
        }

        throw new IllegalStateException("未知的 AGENT_PROVIDER：" + name);
    }

    /**
     * 流式规划的执行线程。规划本身仍是一次阻塞的模型调用，
     * 放到独立线程池里，HTTP 请求线程才能立刻返回 SseEmitter。
     */
    @Bean(name = "agentStreamExecutor", destroyMethod = "shutdown")
    public ThreadPoolTaskExecutor agentStreamExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(64);
        executor.setThreadNamePrefix("agent-stream-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        return executor;
    }
}
