package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.config.AgentProperties;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAiPlannerTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final OpenAiPlanner planner = new OpenAiPlanner(
            new AgentProperties.OpenAi("https://example.test/v1", "key", "qwen-plus", 30),
            mapper, new ToolRegistry());

    @Test
    @SuppressWarnings("unchecked")
    void buildsChatRequestWithToolSchemas() {
        Map<String, Object> body = planner.requestBody("水平翻转", "画布 640×480");

        assertThat(body).containsEntry("model", "qwen-plus").containsEntry("temperature", 0.0);
        List<Map<String, Object>> messages = (List<Map<String, Object>>) body.get("messages");
        assertThat(messages.get(0)).containsEntry("role", "system");
        assertThat(messages.get(0).get("content").toString()).contains("画布 640×480");
        assertThat(messages.get(1)).containsEntry("role", "user").containsEntry("content", "水平翻转");

        List<Map<String, Object>> tools = (List<Map<String, Object>>) body.get("tools");
        Map<String, Object> scale = tools.stream()
                .map(tool -> (Map<String, Object>) tool.get("function"))
                .filter(function -> "scale_layer".equals(function.get("name")))
                .findFirst()
                .orElseThrow();
        Map<String, Object> properties = (Map<String, Object>) ((Map<String, Object>) scale.get("parameters"))
                .get("properties");
        assertThat(properties).containsKeys("layer_id", "factor", "scale_x", "scale_y");
        assertThat(properties).doesNotContainKeys("x", "y");
    }

    @Test
    void parsesToolCallsAndReply() {
        JsonNode node = mapper.readTree("""
                {"choices":[{"message":{"content":"好，正在翻转","tool_calls":[
                  {"id":"c1","type":"function","function":{
                    "name":"flip_layer","arguments":"{\\"direction\\":\\"horizontal\\"}"}}
                ]}}]}
                """);

        PlanResult result = planner.parse(node);

        assertThat(result.reply()).isEqualTo("好，正在翻转");
        assertThat(result.calls()).hasSize(1);
        assertThat(result.calls().get(0).tool()).isEqualTo("flip_layer");
        assertThat(result.calls().get(0).params()).containsEntry("direction", "horizontal");
    }

    @Test
    void rejectsMalformedToolArguments() {
        JsonNode node = mapper.readTree("""
                {"choices":[{"message":{"content":"","tool_calls":[
                  {"id":"c1","type":"function","function":{"name":"flip_layer","arguments":"{"}}
                ]}}]}
                """);

        assertThatThrownBy(() -> planner.parse(node))
                .isInstanceOf(PlannerUnavailableException.class)
                .hasMessageContaining("规划模型");
    }

    @Test
    void rejectsEmptyResponse() {
        JsonNode node = mapper.readTree("{\"choices\":[]}");

        assertThatThrownBy(() -> planner.parse(node))
                .isInstanceOf(PlannerUnavailableException.class);
    }

    @Test
    void accumulatesStreamingDeltasAcrossChunks() {
        List<String> thinking = new ArrayList<>();
        List<String> steps = new ArrayList<>();
        PlanListener listener = new PlanListener() {
            @Override
            public void thinking(String delta) {
                thinking.add(delta);
            }

            @Override
            public void step(String tool, String label) {
                steps.add(tool + ":" + label);
            }
        };
        OpenAiPlanner.StreamAccumulator accumulator = planner.new StreamAccumulator();

        accumulator.accept(mapper.readTree("""
                {"choices":[{"delta":{"reasoning_content":"先确认方向"}}]}
                """), listener);
        accumulator.accept(mapper.readTree("""
                {"choices":[{"delta":{"tool_calls":[
                  {"index":0,"function":{"name":"flip_layer","arguments":"{\\"direct"}}
                ]}}]}
                """), listener);
        accumulator.accept(mapper.readTree("""
                {"choices":[{"delta":{"tool_calls":[
                  {"index":0,"function":{"arguments":"ion\\":\\"horizontal\\"}"}}
                ]}}]}
                """), listener);
        accumulator.accept(mapper.readTree("""
                {"choices":[{"delta":{"content":"好的"}}]}
                """), listener);

        PlanResult result = accumulator.result();

        assertThat(thinking).containsExactly("先确认方向", "好的");
        assertThat(steps).containsExactly("flip_layer:翻转");
        assertThat(result.reply()).isEqualTo("好的");
        assertThat(result.calls()).hasSize(1);
        assertThat(result.calls().get(0).tool()).isEqualTo("flip_layer");
        assertThat(result.calls().get(0).params()).containsEntry("direction", "horizontal");
    }

    @Test
    void streamRequestSetsStreamFlag() {
        Map<String, Object> body = planner.requestBody("水平翻转", "画布 640×480", true);

        assertThat(body).containsEntry("stream", true);
        assertThat(planner.requestBody("水平翻转", "画布 640×480")).doesNotContainKey("stream");
    }
}
