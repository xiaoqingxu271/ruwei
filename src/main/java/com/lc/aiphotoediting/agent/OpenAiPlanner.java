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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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
            - 用户用「先…再…」「然后」「接着」「并且」，或用逗号、顿号并列描述多个动作、多个部位时，
              必须在同一次响应里按顺序调用所有工具，不要只调用第一个。
            - 指令里的每个效果都要被步骤覆盖，多个效果可以写在同一个 replace_region 的 prompt 里。
            - split_layers 只在用户明确说「拆层 / 分层」，或需要把主体单独移动、单独调色时使用。
              用户只是改颜色、换内容、换背景时不要拆层，直接调用 replace_region 或 replace_background。
            - 一旦调用 split_layers，必须在同一次响应里继续调用完成用户目标的后续工具
              （move_layer、adjust_image、replace_region 等）；只返回 split_layers 视为未完成。
            - replace_region 未指定 layer_id 时改最上层整层；prompt 要写清部位与目标效果。
            - 画布有多个图层时，不同图层的效果必须分别调用 replace_region，
              并用 layer_id 点名各自图层，不能合并成一次。
            - 能一步完成的不要拆成多步，最多 8 步。
            - 缺失参数用画布信息与常识补齐，可推断的参数不要反问用户。
            - 用户点名了图层（如「底图」「标题」）就把它的 id 或名字填进 layer_id。
            - 翻转画面用 flip_layer；说了角度用 rotate_layer。
            - 改文字图层的文案、字号或颜色用 set_layer_text，并点名图层。
            - 改尺寸用 crop_canvas，不要编造不存在的工具。
            - 调用工具时不要输出解释或工具名。只有指令与修图无关、或现有工具确实做不到时，
              才用一句中文说明，不要提内部参数。

            示例：用户说「产品改成橙色，背景改成樱花色」时，直接调用一次 replace_region，
            prompt 写「产品主体改为橙色，背景改为樱花粉色，其余保持不变」；只有用户明确要求拆层时才先 split_layers。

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

    /**
     * 流式规划：边读模型逐字输出边回调监听器。若端点不支持流式，
     * 退回一次普通请求，行为与旧版一致。
     */
    @Override
    public PlanResult plan(String goal, String brief, PlanListener listener) {
        PlanListener progress = PlanListener.orNone(listener);
        try {
            return stream(goal, brief, progress);
        } catch (RuntimeException exception) {
            log.warn("流式规划失败，回退到普通请求", exception);
            progress.phase("模型未返回流式结果，正在等待完整计划…");
            return plan(goal, brief);
        }
    }

    private PlanResult stream(String goal, String brief, PlanListener listener) {
        InputStream body;
        try {
            body = api.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .body(requestBody(goal, brief, true))
                    .retrieve()
                    .body(InputStream.class);
        } catch (RuntimeException exception) {
            throw new PlannerUnavailableException("规划模型不可用，请稍后重试", exception);
        }
        if (body == null) {
            throw new PlannerUnavailableException("规划模型返回了空响应");
        }

        listener.phase("模型正在思考…");
        StreamAccumulator accumulator = new StreamAccumulator();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(body, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                String payload = line.substring("data:".length()).strip();
                if (payload.isEmpty()) {
                    continue;
                }
                if ("[DONE]".equals(payload)) {
                    break;
                }
                accumulator.accept(parseChunk(payload), listener);
            }
        } catch (IOException exception) {
            throw new PlannerUnavailableException("规划模型连接中断，请稍后重试", exception);
        }
        return accumulator.result();
    }

    private JsonNode parseChunk(String payload) {
        try {
            return objectMapper.readTree(payload);
        } catch (RuntimeException exception) {
            throw new PlannerUnavailableException("规划模型返回了无法解析的流式数据", exception);
        }
    }

    Map<String, Object> requestBody(String goal, String brief) {
        return requestBody(goal, brief, false);
    }

    Map<String, Object> requestBody(String goal, String brief, boolean stream) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("temperature", 0.0);
        body.put("messages", List.of(
                Map.of("role", "system", "content", SYSTEM.formatted(brief)),
                Map.of("role", "user", "content", goal)));
        body.put("tools", registry.all().stream().map(OpenAiPlanner::toolSchema).toList());
        body.put("tool_choice", "auto");
        if (stream) {
            body.put("stream", true);
        }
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

    /**
     * 把流式 delta 累积成完整计划：content/推理片段实时回调，
     * tool_calls 的参数按 index 拼接，流结束后统一解析。
     */
    final class StreamAccumulator {

        private final StringBuilder reply = new StringBuilder();
        private final Map<Integer, CallBuilder> calls = new TreeMap<>();

        void accept(JsonNode chunk, PlanListener listener) {
            JsonNode choices = chunk.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                return;
            }
            JsonNode delta = choices.get(0).path("delta");
            if (!delta.isObject()) {
                return;
            }

            appendThinking(delta.path("reasoning_content").asText(""), listener);
            appendThinking(delta.path("reasoning").asText(""), listener);
            String content = delta.path("content").asText("");
            if (!content.isEmpty()) {
                reply.append(content);
                listener.thinking(content);
            }

            for (JsonNode item : delta.path("tool_calls")) {
                int index = item.path("index").asInt(0);
                CallBuilder call = calls.computeIfAbsent(index, key -> new CallBuilder());
                JsonNode function = item.path("function");
                String name = function.path("name").asText("");
                if (!name.isEmpty() && !name.equals(call.name)) {
                    call.name = name;
                    listener.step(name, registry.labelOf(name, Map.of()));
                }
                String arguments = function.path("arguments").asText("");
                if (!arguments.isEmpty()) {
                    call.arguments.append(arguments);
                }
            }
        }

        private void appendThinking(String text, PlanListener listener) {
            if (!text.isEmpty()) {
                listener.thinking(text);
            }
        }

        PlanResult result() {
            List<ToolCall> planned = new ArrayList<>();
            for (CallBuilder call : calls.values()) {
                if (call.name.isBlank()) {
                    continue;
                }
                planned.add(new ToolCall(call.name, arguments(call.arguments.toString())));
            }
            return new PlanResult(reply.toString(), planned);
        }
    }

    private static final class CallBuilder {

        private String name = "";
        private final StringBuilder arguments = new StringBuilder();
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
