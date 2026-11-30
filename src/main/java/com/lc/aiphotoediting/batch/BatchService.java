package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.agent.tool.ToolSpec;
import com.lc.aiphotoediting.asset.AssetNotFoundException;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.queue.RunQueue;
import com.lc.aiphotoediting.run.RunQuotaService;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.tool.ToolParamException;
import com.lc.aiphotoediting.tool.ToolParamValidator;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 批量任务提交：一次校验全部图片与步骤，创建一条 {@code batch_process} 任务和逐项记录，
 * 再投递队列。校验失败不产生任务，整体只消耗一次任务配额。
 */
@Service
public class BatchService {

    private static final int MAX_IMAGES = 20;
    private static final int MAX_OPERATIONS = 5;

    private final ToolRunService runs;
    private final BatchItemService items;
    private final AssetService assets;
    private final RunQueue queue;
    private final RunQuotaService quota;
    private final ToolRegistry registry;

    public BatchService(ToolRunService runs, BatchItemService items, AssetService assets,
                        RunQueue queue, RunQuotaService quota, ToolRegistry registry) {
        this.runs = runs;
        this.items = items;
        this.assets = assets;
        this.queue = queue;
        this.quota = quota;
        this.registry = registry;
    }

    public ToolRun create(UUID userId, BatchIn input) {
        List<UUID> assetIds = assetIds(input.assetIds(), userId);
        List<String> formats = formats(input.formats());
        List<Map<String, Object>> operations = operations(input.operations());

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("asset_ids", assetIds.stream().map(UUID::toString).toList());
        params.put("operations", operations);
        params.put("formats", formats);

        quota.check(userId);
        ToolRun run = runs.create(userId, null, BatchTools.TOOL, params);
        try {
            items.createAll(run.getId(), assetIds);
            queue.enqueue(run.getId());
        } catch (RuntimeException exception) {
            runs.cancel(run.getId());
            throw exception;
        }
        return run;
    }

    private List<UUID> assetIds(List<UUID> input, UUID userId) {
        if (input == null || input.isEmpty()) {
            throw new ToolParamException("至少选择一张图片");
        }
        if (input.size() > MAX_IMAGES) {
            throw new ToolParamException("一次最多处理 " + MAX_IMAGES + " 张图片");
        }
        Set<UUID> unique = new LinkedHashSet<>();
        for (UUID assetId : input) {
            if (assetId == null) {
                throw new ToolParamException("图片不存在");
            }
            if (!unique.add(assetId)) {
                throw new ToolParamException("同一张图片不能重复添加");
            }
        }
        for (UUID assetId : unique) {
            if (assets.findForUser(assetId, userId).isEmpty()) {
                throw new AssetNotFoundException("图片不存在");
            }
        }
        return List.copyOf(unique);
    }

    private static List<String> formats(List<String> input) {
        Set<String> normalized = new LinkedHashSet<>();
        if (input == null || input.isEmpty()) {
            // 与设计文档一致：未指定格式时默认 PNG
            normalized.add(BatchEncoder.PNG);
            return List.copyOf(normalized);
        }
        for (String format : input) {
            String value = format == null ? "" : format.strip().toLowerCase(Locale.ROOT);
            if (!BatchEncoder.isSupported(value)) {
                throw new ToolParamException("仅支持导出 PNG 或 JPG");
            }
            normalized.add(value);
        }
        return List.copyOf(normalized);
    }

    private List<Map<String, Object>> operations(List<BatchOperationIn> input) {
        if (input == null || input.isEmpty()) {
            throw new ToolParamException("至少选择一步处理");
        }
        if (input.size() > MAX_OPERATIONS) {
            throw new ToolParamException("最多选择 " + MAX_OPERATIONS + " 步处理");
        }

        List<Map<String, Object>> normalized = new ArrayList<>(input.size());
        Set<String> seen = new LinkedHashSet<>();
        for (BatchOperationIn operation : input) {
            if (operation == null) {
                throw new ToolParamException("处理步骤格式不正确");
            }
            String tool = operation.tool() == null ? "" : operation.tool().strip();
            if (!BatchTools.ALLOWED.contains(tool)) {
                throw new ToolParamException("不支持的批量处理步骤：" + tool);
            }
            if (!seen.add(tool)) {
                throw new ToolParamException("同一步骤不能重复添加");
            }
            Map<String, Object> params = operation.params() == null ? Map.of() : operation.params();
            for (String key : params.keySet()) {
                if (BatchTools.SESSION_ONLY_PARAMS.contains(key)) {
                    throw new ToolParamException("批量处理不支持图层、选区等编辑会话参数");
                }
            }

            ToolSpec spec = registry.specOf(tool);
            Map<String, Object> filtered = filter(spec, params);
            ToolParamValidator.validate(spec, filtered);

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("tool", tool);
            entry.put("params", filtered);
            normalized.add(entry);
        }
        return List.copyOf(normalized);
    }

    /**
     * 只保留工具 schema 里声明的参数；批量每条固定产出一张，数量参数也一并丢弃。
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> filter(ToolSpec spec, Map<String, Object> params) {
        Object raw = spec.schema().get("properties");
        if (!(raw instanceof Map<?, ?> properties)) {
            return Map.of();
        }
        Map<String, Object> filtered = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            String key = entry.getKey();
            if ("count".equals(key) || entry.getValue() == null) {
                continue;
            }
            if (properties.containsKey(key)) {
                filtered.put(key, entry.getValue());
            }
        }
        return filtered;
    }
}
