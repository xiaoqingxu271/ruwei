package com.lc.aiphotoediting.agent;

import com.jayway.jsonpath.JsonPath;
import com.lc.aiphotoediting.security.JwtService;
import com.lc.aiphotoediting.session.SessionToolService;
import com.lc.aiphotoediting.storage.StorageService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AgentConversationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StorageService storage;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private AgentTurnRepository turns;

    @Autowired
    private SessionToolService sessionTools;

    @Autowired
    private AgentService agent;

    @Autowired
    private JwtService jwt;

    @Autowired
    private com.lc.aiphotoediting.queue.RunQueue queue;

    @BeforeEach
    void requireInfrastructure() {
        try {
            storage.ensureBucket();
            try (var connection = redis.getConnectionFactory().getConnection()) {
                connection.ping();
            }
        } catch (RuntimeException exception) {
            Assumptions.abort("MinIO 或 Redis 不可用，跳过 Agent 测试");
        }
    }

    @Test
    void singleStepExecutesImmediately() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        String body = send(session, sessionId, "水平翻转")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("succeeded"))
                .andExpect(jsonPath("$.reply").value(containsString("水平翻转")))
                .andExpect(jsonPath("$.steps", hasSize(1)))
                .andExpect(jsonPath("$.steps[0].tool").value("flip_layer"))
                .andExpect(jsonPath("$.steps[0].label").value("水平翻转"))
                .andExpect(jsonPath("$.steps[0].status").value("succeeded"))
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(
                        (String) JsonPath.read(body, "$.steps[0].run_id"))
                .isNotBlank();

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.document.layers[0].transform.scale_x").value(-1.0))
                .andExpect(jsonPath("$.can_undo").value(true));
    }

    @Test
    void multiStepWaitsForConfirmationThenExecutes() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        String turn = send(session, sessionId, "先水平翻转，再旋转90度")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("queued"))
                .andExpect(jsonPath("$.steps", hasSize(2)))
                .andExpect(jsonPath("$.steps[0].status").value("pending"))
                .andExpect(jsonPath("$.steps[1].status").value("pending"))
                .andExpect(jsonPath("$.steps[1].depends_on[0]").value("s1"))
                .andExpect(jsonPath("$.reply").value(containsString("确认后开始")))
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(turn, "$.id");

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.document.layers[0].transform.scale_x").value(1.0))
                .andExpect(jsonPath("$.document.layers[0].transform.rotation").value(0.0));

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/confirm")
                        .cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("succeeded"))
                .andExpect(jsonPath("$.reply").value(containsString("已完成 2 步")))
                .andExpect(jsonPath("$.steps[0].status").value("succeeded"))
                .andExpect(jsonPath("$.steps[1].status").value("succeeded"));

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.document.layers[0].transform.scale_x").value(-1.0))
                .andExpect(jsonPath("$.document.layers[0].transform.rotation").value(90.0));
    }

    @Test
    void runsQueuedAgentStepAndCompletesPlan() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        String original = JsonPath.read(mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andReturn().getResponse().getContentAsString(), "$.current_asset_id");

        String body = send(session, sessionId, "调色亮一点")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("running"))
                .andExpect(jsonPath("$.steps", hasSize(1)))
                .andExpect(jsonPath("$.steps[0].tool").value("adjust_image"))
                .andExpect(jsonPath("$.steps[0].status").value("queued"))
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(
                (String) JsonPath.read(body, "$.steps[0].run_id")).isNotBlank();

        awaitTurnSettled(session, sessionId);

        mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                .andExpect(jsonPath("$[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[0].status").value("succeeded"));

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.assets", hasSize(2)))
                .andExpect(jsonPath("$.current_asset_id")
                        .value(org.hamcrest.Matchers.not(original)));
    }

    @Test
    void pinsSelectionIntoQueuedAgentPlan() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        String selected = mvc.perform(post("/api/sessions/" + sessionId + "/selection")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":1,\"points\":[{\"x\":0.5,\"y\":0.5}]}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String maskId = JsonPath.read(selected, "$.mask.id");

        String body = send(session, sessionId, "先调色再消除选中的衣服")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("queued"))
                .andExpect(jsonPath("$.steps", hasSize(2)))
                .andExpect(jsonPath("$.steps[0].tool").value("adjust_image"))
                .andExpect(jsonPath("$.steps[1].tool").value("erase_region"))
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(body, "$.id");

        AgentTurn turn = turns.findById(UUID.fromString(turnId)).orElseThrow();
        java.util.Map<String, Object> adjust =
                (java.util.Map<String, Object>) turn.getPlan().get(0).get("params");
        java.util.Map<String, Object> erase =
                (java.util.Map<String, Object>) turn.getPlan().get(1).get("params");
        org.assertj.core.api.Assertions.assertThat(adjust).doesNotContainKey("mask_asset_id");
        org.assertj.core.api.Assertions.assertThat(erase)
                .containsEntry("mask_asset_id", maskId);

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/confirm")
                        .cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("running"));

        awaitTurnSettled(session, sessionId);

        mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                .andExpect(jsonPath("$[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[1].status").value("succeeded"));

        mvc.perform(get("/api/sessions/" + sessionId + "/selection").cookie(session))
                .andExpect(status().isNoContent());
    }

    @Test
    void chainsQueuedStepsAfterConfirmation() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        String original = JsonPath.read(mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andReturn().getResponse().getContentAsString(), "$.current_asset_id");

        String body = send(session, sessionId, "先调色再换背景")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("queued"))
                .andExpect(jsonPath("$.steps", hasSize(2)))
                .andExpect(jsonPath("$.steps[0].tool").value("adjust_image"))
                .andExpect(jsonPath("$.steps[1].tool").value("replace_background"))
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(body, "$.id");

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/confirm")
                        .cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("running"))
                .andExpect(jsonPath("$.steps[0].status").value("queued"));

        awaitTurnSettled(session, sessionId);

        mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                .andExpect(jsonPath("$[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[1].status").value("succeeded"));

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.revision").value(3))
                .andExpect(jsonPath("$.assets", hasSize(3)))
                .andExpect(jsonPath("$.current_asset_id")
                        .value(org.hamcrest.Matchers.not(original)));
    }

    private void awaitTurnSettled(Cookie session, String sessionId) throws Exception {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            String body = mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            String turnStatus = JsonPath.read(body, "$[0].status");
            if ("succeeded".equals(turnStatus) || "failed".equals(turnStatus)
                    || "canceled".equals(turnStatus)) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Agent 对话未在 15 秒内完成");
    }

    @Test
    void continuesPlanAfterAsyncStepCompletes() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        String turnBody = send(session, sessionId, "先水平翻转，再旋转90度")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(turnBody, "$.id");

        // 模拟异步步骤完成：先真正执行第一步，再把 run_id 回填成 running 计划
        var output = sessionTools.invoke(userId(session), UUID.fromString(sessionId),
                new com.lc.aiphotoediting.session.dto.ToolInvokeIn(
                        "flip_layer", java.util.Map.of("direction", "horizontal")));
        String runId = output.run().id().toString();

        AgentTurn turn = turns.findById(UUID.fromString(turnId)).orElseThrow();
        java.util.List<java.util.Map<String, Object>> plan =
                com.lc.aiphotoediting.agent.AgentPlan.copy(turn.getPlan());
        plan.get(0).put("run_id", runId);
        plan.get(0).put("status", "running");
        turn.setPlan(plan);
        turn.setStatus(com.lc.aiphotoediting.run.RunStatus.running);
        turns.save(turn);

        agent.continuePlan(UUID.fromString(runId));

        mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[0].run_id").value(runId))
                .andExpect(jsonPath("$[0].steps[1].status").value("succeeded"));

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.document.layers[0].transform.scale_x").value(-1.0))
                .andExpect(jsonPath("$.document.layers[0].transform.rotation").value(90.0));
    }

    @Test
    void ignoresRepeatedContinueCallback() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        String turnBody = send(session, sessionId, "先水平翻转，再旋转90度")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(turnBody, "$.id");

        var output = sessionTools.invoke(userId(session), UUID.fromString(sessionId),
                new com.lc.aiphotoediting.session.dto.ToolInvokeIn(
                        "flip_layer", java.util.Map.of("direction", "horizontal")));
        String runId = output.run().id().toString();

        AgentTurn turn = turns.findById(UUID.fromString(turnId)).orElseThrow();
        java.util.List<java.util.Map<String, Object>> plan = AgentPlan.copy(turn.getPlan());
        plan.get(0).put("run_id", runId);
        plan.get(0).put("status", "running");
        turn.setPlan(plan);
        turn.setStatus(com.lc.aiphotoediting.run.RunStatus.running);
        turns.save(turn);

        agent.continuePlan(UUID.fromString(runId));
        agent.continuePlan(UUID.fromString(runId));

        mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                .andExpect(jsonPath("$[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[1].status").value("succeeded"));
        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.revision").value(3))
                .andExpect(jsonPath("$.document.layers[0].transform.scale_x").value(-1.0))
                .andExpect(jsonPath("$.document.layers[0].transform.rotation").value(90.0));
    }

    @Test
    void duplicateQueueDeliveryDoesNotRepeatEdit() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        var prepared = sessionTools.prepareQueued(userId(session), UUID.fromString(sessionId),
                new com.lc.aiphotoediting.session.dto.ToolInvokeIn(
                        "adjust_image", java.util.Map.of("brightness", 0.2)));
        String runId = prepared.run().id().toString();
        queue.enqueue(UUID.fromString(runId));
        queue.enqueue(UUID.fromString(runId));

        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            String body = mvc.perform(get("/api/runs/" + runId).cookie(session))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            String status = JsonPath.read(body, "$.status");
            if ("succeeded".equals(status) || "failed".equals(status)) {
                break;
            }
            Thread.sleep(100);
        }

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.revision").value(2));
        // 会话创建时已有 1 条基线记录，重复投递不应新增第 3 条
        mvc.perform(get("/api/sessions/" + sessionId + "/history").cookie(session))
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void cancelsQueuedPlan() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        String turn = send(session, sessionId, "先水平翻转，再旋转90度")
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(turn, "$.id");

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/cancel")
                        .cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("canceled"))
                .andExpect(jsonPath("$.reply").value("已取消，剩余步骤未执行。"))
                .andExpect(jsonPath("$.steps[0].status").value("canceled"))
                .andExpect(jsonPath("$.steps[1].status").value("canceled"));

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/confirm")
                        .cookie(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("当前没有待确认的步骤"));
    }

    @Test
    void singleApprovalStepWaitsForConfirmation() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        String turn = send(session, sessionId, "把背景换成海滩")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("queued"))
                .andExpect(jsonPath("$.steps", hasSize(1)))
                .andExpect(jsonPath("$.steps[0].tool").value("replace_background"))
                .andExpect(jsonPath("$.steps[0].status").value("waiting"))
                .andExpect(jsonPath("$.steps[0].needs_approval").value(true))
                .andExpect(jsonPath("$.reply").value(containsString("确认")))
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(turn, "$.id");

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.assets", hasSize(1)));

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/confirm")
                        .cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("running"))
                .andExpect(jsonPath("$.steps[0].status").value("queued"));

        awaitTurnSettled(session, sessionId);

        mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                .andExpect(jsonPath("$[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[0].status").value("succeeded"));
        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.assets", hasSize(2)));
    }

    @Test
    void mixedPlanMarksApprovalStepWaiting() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        String turn = send(session, sessionId, "先调色再换背景")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("queued"))
                .andExpect(jsonPath("$.steps[0].status").value("pending"))
                .andExpect(jsonPath("$.steps[0].needs_approval").value(false))
                .andExpect(jsonPath("$.steps[1].status").value("waiting"))
                .andExpect(jsonPath("$.steps[1].needs_approval").value(true))
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(turn, "$.id");

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/confirm")
                        .cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("running"));

        awaitTurnSettled(session, sessionId);

        mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                .andExpect(jsonPath("$[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[0].status").value("succeeded"))
                .andExpect(jsonPath("$[0].steps[1].status").value("succeeded"));
    }

    @Test
    void cancelsQueuedRunWhenCancelingPlan() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        String turn = send(session, sessionId, "先水平翻转，再旋转90度")
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(turn, "$.id");

        var prepared = sessionTools.prepareQueued(userId(session), UUID.fromString(sessionId),
                new com.lc.aiphotoediting.session.dto.ToolInvokeIn(
                        "adjust_image", java.util.Map.of("brightness", 0.1)));
        String runId = prepared.run().id().toString();

        AgentTurn stored = turns.findById(UUID.fromString(turnId)).orElseThrow();
        java.util.List<java.util.Map<String, Object>> plan = AgentPlan.copy(stored.getPlan());
        plan.get(0).put("run_id", runId);
        plan.get(0).put("status", "queued");
        stored.setPlan(plan);
        stored.setStatus(com.lc.aiphotoediting.run.RunStatus.running);
        turns.save(stored);

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/cancel")
                        .cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("canceled"));

        mvc.perform(get("/api/runs/" + runId).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("canceled"));
    }

    @Test
    void rejectsWholePlanBeforeExecutingWhenAParamIsInvalid() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        send(session, sessionId, "先水平翻转，再裁剪成 99:99")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("failed"))
                .andExpect(jsonPath("$.error").value(containsString("不支持的画幅比例")))
                .andExpect(jsonPath("$.steps", hasSize(2)))
                .andExpect(jsonPath("$.steps[0].status").value("pending"))
                .andExpect(jsonPath("$.steps[1].status").value("failed"));

        mvc.perform(get("/api/sessions/" + sessionId).cookie(session))
                .andExpect(jsonPath("$.document.layers[0].transform.scale_x").value(1.0));
    }

    @Test
    void repliesWithoutPlanForUnknownInstruction() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        send(session, sessionId, "今天天气不错")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("succeeded"))
                .andExpect(jsonPath("$.steps", hasSize(0)))
                .andExpect(jsonPath("$.reply").value(containsString("没太理解")));
    }

    @Test
    void reportsFailedToolAndAllowsRetry() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        String turn = send(session, sessionId, "裁剪成 99:99")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("failed"))
                .andExpect(jsonPath("$.error").value(containsString("不支持的画幅比例")))
                .andExpect(jsonPath("$.steps[0].status").value("failed"))
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(turn, "$.id");

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/retry")
                        .cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("failed"));
    }

    @Test
    void listsTurnsInOrder() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        send(session, sessionId, "水平翻转");
        send(session, sessionId, "垂直翻转");

        mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].goal").value("水平翻转"))
                .andExpect(jsonPath("$[1].goal").value("垂直翻转"));
    }

    @Test
    void staleTurnCopyCannotOverwriteTheClaimedOne() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        String turn = send(session, sessionId, "先水平翻转，再旋转90度")
                .andReturn().getResponse().getContentAsString();
        UUID turnId = UUID.fromString(JsonPath.read(turn, "$.id"));

        AgentTurn claimed = turns.findById(turnId).orElseThrow();
        AgentTurn stale = turns.findById(turnId).orElseThrow();
        claimed.setStatus(com.lc.aiphotoediting.run.RunStatus.running);
        turns.saveAndFlush(claimed);

        stale.setStatus(com.lc.aiphotoediting.run.RunStatus.running);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> turns.saveAndFlush(stale))
                .isInstanceOf(org.springframework.dao.OptimisticLockingFailureException.class);

        org.assertj.core.api.Assertions.assertThat(turns.findById(turnId).orElseThrow().getStatus())
                .isEqualTo(com.lc.aiphotoediting.run.RunStatus.running);
    }

    @Test
    void rejectsUnknownTurnAndInvalidActions() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);
        String turn = send(session, sessionId, "水平翻转")
                .andReturn().getResponse().getContentAsString();
        String turnId = JsonPath.read(turn, "$.id");

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/"
                        + UUID.randomUUID() + "/confirm").cookie(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("对话不存在"));

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/confirm")
                        .cookie(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("当前没有待确认的步骤"));

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/cancel")
                        .cookie(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("当前没有可取消的步骤"));

        mvc.perform(post("/api/sessions/" + sessionId + "/messages/" + turnId + "/retry")
                        .cookie(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("没有失败的步骤可重试"));
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(get("/api/sessions/" + UUID.randomUUID() + "/messages"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void streamsPlanningProgressAndFinalTurn() throws Exception {
        Cookie session = register();
        String sessionId = newSession(session);

        MvcResult result = mvc.perform(post("/api/sessions/" + sessionId + "/messages/stream")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"水平翻转\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        result.getAsyncResult(10_000);

        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().string(containsString("event:phase")))
                .andExpect(content().string(containsString("event:turn")))
                .andExpect(content().string(containsString("\"status\":\"succeeded\"")))
                .andExpect(content().string(containsString("水平翻转")));

        mvc.perform(get("/api/sessions/" + sessionId + "/messages").cookie(session))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].goal").value("水平翻转"))
                .andExpect(jsonPath("$[0].steps[0].status").value("succeeded"));
    }

    @Test
    void streamRejectsForeignSession() throws Exception {
        Cookie session = register();

        mvc.perform(post("/api/sessions/" + UUID.randomUUID() + "/messages/stream")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"水平翻转\"}"))
                .andExpect(status().isNotFound());
    }

    private org.springframework.test.web.servlet.ResultActions send(
            Cookie session, String sessionId, String text) throws Exception {
        return mvc.perform(post("/api/sessions/" + sessionId + "/messages")
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + text + "\"}"));
    }

    private String newSession(Cookie session) throws Exception {
        String assetId = upload(session, png(640, 480));
        MvcResult created = mvc.perform(post("/api/sessions")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current_asset_id\":\"" + assetId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    }

    private String upload(Cookie session, byte[] data) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "source.png", "image/png", data);
        MvcResult uploaded = mvc.perform(multipart("/api/assets").file(file).cookie(session))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
    }

    private UUID userId(Cookie session) {
        return jwt.read(session.getValue()).orElseThrow();
    }

    private Cookie register() throws Exception {
        String username = "agent_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return result.getResponse().getCookie("session");
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
