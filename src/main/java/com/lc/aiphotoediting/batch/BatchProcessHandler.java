package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.asset.ImageProbe;
import com.lc.aiphotoediting.config.ImageWorkGuard;
import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.storage.StorageService;
import com.lc.aiphotoediting.tool.ToolException;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 批量任务执行器：逐张读取素材、按提交顺序跑像素管线、落库产物。
 * 单张失败只标记该项，不中断整批；恢复重跑时跳过已成功的图片。
 */
@Component
public class BatchProcessHandler implements ToolHandler {

    private static final Logger log = LoggerFactory.getLogger(BatchProcessHandler.class);
    private static final int BUFFER_BYTES = 64 * 1024;

    private final ToolRunService runs;
    private final BatchItemService items;
    private final AssetService assets;
    private final StorageService storage;
    private final BatchPipeline pipeline;
    private final ImageWorkGuard guard;

    public BatchProcessHandler(ToolRunService runs, BatchItemService items,
                               AssetService assets, StorageService storage,
                               BatchPipeline pipeline, ImageWorkGuard guard) {
        this.runs = runs;
        this.items = items;
        this.assets = assets;
        this.storage = storage;
        this.pipeline = pipeline;
        this.guard = guard;
    }

    @Override
    public String tool() {
        return BatchTools.TOOL;
    }

    @Override
    public Map<String, Object> execute(ToolRun run) {
        List<BatchOperation> operations = operations(run.getParams());
        List<String> formats = formats(run.getParams());
        List<BatchItem> batchItems = items.itemsOf(run.getId());
        if (batchItems.isEmpty()) {
            throw new ToolException("任务缺少待处理图片");
        }

        String steps = operations.stream()
                .map(operation -> BatchTools.label(operation.tool()))
                .collect(Collectors.joining(" → "));
        int succeeded = 0;
        int failed = 0;
        int total = batchItems.size();
        for (int index = 0; index < total; index++) {
            BatchItem item = batchItems.get(index);
            if (item.getStatus() == BatchItemStatus.succeeded) {
                succeeded++;
                continue;
            }
            // 恢复重跑时保留上次已判定失败的图片，不重复调用模型，也不让 start() 抛异常卡住任务
            if (item.getStatus() == BatchItemStatus.failed) {
                failed++;
                continue;
            }
            if (runs.load(run.getId()).getStatus() != RunStatus.running) {
                break;
            }

            int percent = 5 + Math.round(index * 90f / total);
            runs.report(run.getId(), percent,
                    "第 " + (index + 1) + "/" + total + " 张：" + steps, null);
            items.markRunning(item.getId());
            try {
                byte[] input = read(item.getAssetId(), run.getUserId());
                byte[] output = pipeline.apply(input, operations,
                        () -> runs.load(run.getId()).getStatus() == RunStatus.running);
                List<Map<String, Object>> outputs = store(run.getUserId(), output, formats);
                items.markSucceeded(item.getId(), outputs);
                succeeded++;
            } catch (BatchCanceledException canceled) {
                // 任务已被用户取消：当前项保持 running，整批不再继续
                break;
            } catch (RuntimeException exception) {
                log.warn("批量处理单张失败 run={} item={}", run.getId(), item.getId(), exception);
                items.markFailed(item.getId(), message(exception));
                failed++;
            }
        }

        if (succeeded == 0) {
            throw new ToolException("全部图片处理失败");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("succeeded", succeeded);
        result.put("failed", failed);
        return result;
    }

    private List<Map<String, Object>> store(UUID userId, byte[] output, List<String> formats) {
        List<Map<String, Object>> outputs = new ArrayList<>(formats.size());
        for (String format : formats) {
            byte[] encoded = guard.run(() -> BatchEncoder.encode(output, format));
            Asset asset = assets.createGenerated(
                    userId, encoded, AssetKind.export, AssetSource.tool);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("asset_id", asset.getId().toString());
            entry.put("format", format);
            outputs.add(entry);
        }
        return outputs;
    }

    /**
     * 边读边计数：上传上限 20 MB，损坏或超限的对象在读完前就中止。
     */
    private byte[] read(UUID assetId, UUID userId) {
        Asset asset = assets.findForUser(assetId, userId)
                .orElseThrow(() -> new ToolException("图片不存在"));
        try (InputStream input = storage.get(asset.getStorageKey())) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[BUFFER_BYTES];
            int read;
            long total = 0;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > ImageProbe.MAX_FILE_BYTES) {
                    throw new ToolException("图片超过 20 MB 上限");
                }
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new ToolException("读取图片失败");
        }
    }

    private static List<BatchOperation> operations(Map<String, Object> params) {
        Object raw = params.get("operations");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new ToolException("任务缺少处理步骤");
        }
        List<BatchOperation> operations = new ArrayList<>(list.size());
        for (Object value : list) {
            if (!(value instanceof Map<?, ?> map)) {
                throw new ToolException("处理步骤格式不正确");
            }
            Object tool = map.get("tool");
            if (tool == null) {
                throw new ToolException("处理步骤缺少工具名");
            }
            Map<String, Object> args = new LinkedHashMap<>();
            if (map.get("params") instanceof Map<?, ?> rawArgs) {
                for (Map.Entry<?, ?> entry : rawArgs.entrySet()) {
                    args.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
            operations.add(new BatchOperation(tool.toString(), args));
        }
        return List.copyOf(operations);
    }

    private static List<String> formats(Map<String, Object> params) {
        Object raw = params.get("formats");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new ToolException("任务缺少导出格式");
        }
        List<String> formats = new ArrayList<>(list.size());
        for (Object value : list) {
            String format = String.valueOf(value);
            if (!BatchEncoder.isSupported(format)) {
                throw new ToolException("不支持的导出格式：" + format);
            }
            formats.add(format);
        }
        return List.copyOf(formats);
    }

    private static String message(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? "处理失败，请重试" : message;
    }
}
