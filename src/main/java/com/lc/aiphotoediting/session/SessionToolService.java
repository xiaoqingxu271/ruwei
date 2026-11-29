package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.agent.tool.UnknownToolException;
import com.lc.aiphotoediting.agent.tool.ToolSpec;
import com.lc.aiphotoediting.canvas.CanvasEdits;
import com.lc.aiphotoediting.canvas.CanvasToolException;
import com.lc.aiphotoediting.canvas.CropRect;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.queue.QueueException;
import com.lc.aiphotoediting.queue.RunQueue;
import com.lc.aiphotoediting.ratio.Ratio;
import com.lc.aiphotoediting.run.RunOutputService;
import com.lc.aiphotoediting.run.RunQuotaService;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.dto.SessionDetailOut;
import com.lc.aiphotoediting.session.dto.ToolInvokeIn;
import com.lc.aiphotoediting.session.dto.ToolInvokeOut;
import com.lc.aiphotoediting.tool.ToolParamValidator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 会话内的画布工具。均为同步、纯文档变更，不调用生成模型。
 */
@Service
public class SessionToolService {

    private static final Set<String> DOCUMENT_TOOLS = Set.of(
            "move_layer",
            "scale_layer",
            "rotate_layer",
            "flip_layer",
            "set_layer_opacity",
            "set_layer_visible",
            "set_layer_text",
            "reorder_layer",
            "crop_canvas");

    private final SessionService sessions;
    private final ToolRunService runs;
    private final RunOutputService outputs;
    private final ToolRegistry registry;
    private final RunQueue queue;
    private final RunQuotaService quota;
    private final TransactionTemplate transactions;

    public SessionToolService(SessionService sessions, ToolRunService runs,
                              RunOutputService outputs, ToolRegistry registry,
                              RunQueue queue, RunQuotaService quota,
                              PlatformTransactionManager txManager) {
        this.sessions = sessions;
        this.runs = runs;
        this.outputs = outputs;
        this.registry = registry;
        this.queue = queue;
        this.quota = quota;
        this.transactions = new TransactionTemplate(txManager);
    }

    public ToolInvokeOut invoke(UUID userId, UUID sessionId, ToolInvokeIn input) {
        ToolSpec spec = registry.specOf(input.tool());
        if (spec.queued()) {
            // 先提交任务再入队，避免 worker 先于事务提交读到不存在的 run
            ToolInvokeOut prepared = prepareQueued(userId, sessionId, input);
            enqueue(prepared.run().id());
            return prepared;
        }
        ToolParamValidator.validate(spec, input.params());
        if (!DOCUMENT_TOOLS.contains(input.tool())) {
            throw new UnknownToolException(input.tool());
        }
        return transactions.execute(status -> invokeSync(userId, sessionId, input));
    }

    /**
     * 只创建异步任务，不投递。Agent 需要先把 run_id 写进计划，再调用 {@link #enqueue(UUID)}。
     */
    public ToolInvokeOut prepareQueued(UUID userId, UUID sessionId, ToolInvokeIn input) {
        ToolSpec spec = registry.specOf(input.tool());
        if (!spec.queued()) {
            throw new UnknownToolException(input.tool());
        }
        ToolParamValidator.validate(spec, input.params());
        SessionDetailOut current = sessions.detail(userId, sessionId);
        quota.check(userId);
        ToolRun run = runs.create(userId, sessionId, input.tool(), input.params());
        return new ToolInvokeOut(outputs.output(run), current);
    }

    public void enqueue(UUID runId) {
        try {
            queue.enqueue(runId);
        } catch (QueueException exception) {
            runs.cancel(runId);
            throw exception;
        }
    }

    private ToolInvokeOut invokeSync(UUID userId, UUID sessionId, ToolInvokeIn input) {
        LayerDocument current = sessions.document(userId, sessionId);
        LayerDocument next = apply(input.tool(), current, input.params());

        ToolRun run = runs.create(userId, sessionId, input.tool(), input.params());
        runs.start(run.getId());
        SessionDetailOut detail = sessions.applyToolDocument(
                userId, sessionId, input.tool(), input.params(), next);
        ToolRun done = runs.succeed(run.getId(), Map.of());
        return new ToolInvokeOut(outputs.output(done), detail);
    }

    private static LayerDocument apply(String tool, LayerDocument document,
                                       Map<String, Object> params) {
        String layerId = string(params, "layer_id");
        return switch (tool) {
            case "move_layer" -> CanvasEdits.move(document, layerId,
                    number(params, "x"), number(params, "y"),
                    number(params, "dx"), number(params, "dy"));
            case "scale_layer" -> CanvasEdits.scale(document, layerId,
                    number(params, "factor"), number(params, "scale_x"),
                    number(params, "scale_y"), number(params, "x"), number(params, "y"));
            case "rotate_layer" -> CanvasEdits.rotate(document, layerId,
                    number(params, "angle"), number(params, "rotation"));
            case "flip_layer" -> CanvasEdits.flip(document, layerId,
                    requiredString(params, "direction"));
            case "set_layer_opacity" -> CanvasEdits.setOpacity(document, layerId,
                    requiredNumber(params, "opacity"));
            case "set_layer_visible" -> CanvasEdits.setVisible(document, layerId,
                    requiredBoolean(params, "visible"));
            case "set_layer_text" -> CanvasEdits.setText(document, layerId,
                    requiredString(params, "text"),
                    optionalInt(params, "font_size"), string(params, "fill"));
            case "reorder_layer" -> CanvasEdits.reorder(document, layerId,
                    requiredString(params, "place"));
            case "crop_canvas" -> CanvasEdits.crop(document,
                    optionalRatio(params), optionalCropRect(params));
            default -> throw new UnknownToolException(tool);
        };
    }

    private static Double number(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private static double requiredNumber(Map<String, Object> params, String key) {
        Double value = number(params, key);
        if (value == null) {
            throw new CanvasToolException("缺少参数：" + key);
        }
        return value;
    }

    private static Integer optionalInt(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value instanceof Number number ? number.intValue() : null;
    }

    private static String string(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value == null ? null : value.toString();
    }

    private static String requiredString(Map<String, Object> params, String key) {
        String value = string(params, key);
        if (value == null || value.isBlank()) {
            throw new CanvasToolException("缺少参数：" + key);
        }
        return value;
    }

    private static boolean requiredBoolean(Map<String, Object> params, String key) {
        Object value = params.get(key);
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw new CanvasToolException("缺少参数：" + key);
    }

    private static Ratio optionalRatio(Map<String, Object> params) {
        String value = string(params, "ratio");
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Ratio.fromValue(value);
        } catch (IllegalArgumentException exception) {
            throw new CanvasToolException(exception.getMessage());
        }
    }

    private static CropRect optionalCropRect(Map<String, Object> params) {
        Object raw = params.get("rect");
        if (!(raw instanceof Map<?, ?> map)) {
            return null;
        }
        Map<String, Object> rect = new LinkedHashMap<>();
        map.forEach((key, value) -> rect.put(String.valueOf(key), value));
        return new CropRect(
                requiredNumber(rect, "x"),
                requiredNumber(rect, "y"),
                requiredNumber(rect, "width"),
                requiredNumber(rect, "height"));
    }
}
