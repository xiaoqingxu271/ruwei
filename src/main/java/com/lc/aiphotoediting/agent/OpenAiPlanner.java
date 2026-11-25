package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.agent.tool.ToolSpec;
import com.lc.aiphotoediting.config.AgentProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容的 Chat Completions 规划器（DashScope 兼容模式等）。
 * 只依赖 RestClient，不引入额外 SDK；工具签名来自 {@link ToolRegistry}。
 */
public class OpenAiPlanner implements Planner {

    private static final Logger log = LoggerFactory.getLogger(OpenAiPlanner.class);

    private static final String DEFAULT_BASE_URL =
            "https://dashscope.aliyuncs.com/compatible-mode/v1";
    private static final String DEFAULT_MODEL = "qwen-plus";
    private static final int DEFAULT_TIMEOUT_SECONDS = 60;

    private static final String SYSTEM = """
            你是电商图片修图助手，通过调用工具完成用户的修图请求。

            规则：
            - 只能使用已提供的工具。一次响应可以包含多个 tool_calls，每个代表一步，按完成先后排列。
            - 用户用「先…再…」「然后」「接着」「并且」描述多个动作时，必须在同一次响应里
              按顺序调用所有工具，不要只调用第一个。
            - 能一步完成的不要拆成多步，最多 8 步。
            - 缺失参数用画布信息与常识补齐，可推断的参数不要反问用户。
            - 用户点名了图层（如「底图」「标题」）就把它的 id 或名字填进 layer_id。
            - 翻转画面用 flip_layer；说了角度用 rotate_layer。
            - 改文字图层的文案、字号或颜色用 set_layer_text，并点名图层。
            - 改尺寸用 crop_canvas，不要编造不存在的工具。
            - 调用工具时不要输出解释或工具名。只有指令与修图无关、或现有工具确实做不到时，
              才用一句中文说明，不要提内部参数。

            当前画布：%s""";

    private final String model;
    private final RestClient api;
    private final ObjectMapper objectMapper;
    private final ToolRegistry registry;

    public OpenAiPlanner(AgentProperties.OpenAi config, ObjectMapper objectMapper,
                         ToolRegistry registry) {
        if (config == null || config.apiKey() == null || config.apiKey().isBlank()) {
            throw new PlannerUnavailableException("未配置 app.agent.openai.api-key，对话指令不可用");
        }
        String baseUrl = blankToDefault(config.baseUrl(), DEFAULT_BASE_URL);
        this.model = blankToDefault(config.model(), DEFAULT_MODEL);
        this.objectMapper = objectMapper;
        this.registry = registry;

        int timeout = config.timeoutSeconds() > 0
                ? config.timeoutSeconds()
                : DEFAULT_TIMEOUT_SECONDS;
        this.api = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + config.apiKey())
                .requestFactory(requestFactory(Duration.ofSeconds(timeout)))
                .build();
    }

    @Override
    public PlanResult plan(String goal, String brief) {
        try {
            JsonNode response = api.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody(goal, brief))
                    .retrieve()
                    .body(JsonNode.class);
            return parse(response);
        } catch (PlannerUnavailableException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            log.warn("规划模型调用失败", exception);
            throw new PlannerUnavailableException("规划模型不可用，请稍后重试", exception);
        }
    }

    Map<String, Object> requestBody(String goal, String brief) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("temperature", 0.0);
        body.put("messages", List.of(
                Map.of("role", "system", "content", SYSTEM.formatted(brief)),
                Map.of("role", "user", "content", goal)));
        body.put("tools", registry.all().stream().map(OpenAiPlanner::toolSchema).toList());
        body.put("tool_choice", "auto");
        return body;
    }

    private static Map<String, Object> toolSchema(ToolSpec spec) {
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", spec.name());
        function.put("description", spec.description());
        function.put("parameters", spec.agentSchema());
        return Map.of("type", "function", "function", function);
    }

    PlanResult parse(JsonNode response) {
        JsonNode choices = response.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            throw new PlannerUnavailableException("规划模型返回了空响应");
        }
        JsonNode message = choices.get(0).path("message");
        String reply = message.path("content").asText("");

        List<ToolCall> calls = new ArrayList<>();
        for (JsonNode item : message.path("tool_calls")) {
            JsonNode function = item.path("function");
            String name = function.path("name").asText("");
            if (name.isBlank()) {
                continue;
            }
            calls.add(new ToolCall(name, arguments(function.path("arguments").asText(""))));
        }
        return new PlanResult(reply, calls);
    }

    private Map<String, Object> arguments(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {
            });
        } catch (RuntimeException exception) {
            throw new PlannerUnavailableException("规划模型返回了无法解析的工具参数", exception);
        }
    }

    private static SimpleClientHttpRequestFactory requestFactory(Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(readTimeout);
        return factory;
    }

    private static String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.strip();
    }
}
