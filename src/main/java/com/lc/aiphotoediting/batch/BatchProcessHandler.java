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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * 批量任务执行器：多张图片按有界并发读取、跑像素管线、落库产物。
 * 并发度由 {@code app.batch.concurrency} 控制（默认 3），兼顾速度与单机内存；
 * 单张失败只标记该项，不中断整批；恢复重跑时跳过已终态的图片。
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
    private final int concurrency;

    public BatchProcessHandler(ToolRunService runs, BatchItemService items,
                               AssetService assets, StorageService storage,
                               BatchPipeline pipeline, ImageWorkGuard guard,
                               @Value("${app.batch.concurrency:3}") int concurrency) {
        this.runs = runs;
        this.items = items;
        this.assets = assets;
        this.storage = storage;
        this.pipeline = pipeline;
        this.guard = guard;
        this.concurrency = Math.max(1, concurrency);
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
        int total = batchItems.size();
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();
        AtomicInteger completed = new AtomicInteger();
        AtomicBoolean canceled = new AtomicBoolean();

        List<Callable<Void>> tasks = new ArrayList<>(total);
        for (int index = 0; index < total; index++) {
            BatchItem item = batchItems.get(index);
            if (item.getStatus() == BatchItemStatus.succeeded) {
                succeeded.incrementAndGet();
                completed.incrementAndGet();
                continue;
            }
            // 恢复重跑时保留上次已判定失败的图片，不重复调用模型，也不让 start() 抛异常卡住任务
            if (item.getStatus() == BatchItemStatus.failed) {
                failed.incrementAndGet();
                completed.incrementAndGet();
                continue;
            }
            int position = index;
            tasks.add(() -> {
                processItem(run, item, position, total, steps, operations, formats,
                        succeeded, failed, completed, canceled);
                return null;
            });
        }

        if (!tasks.isEmpty()) {
            int workers = Math.min(concurrency, tasks.size());
            try (var executor = Executors.newFixedThreadPool(workers)) {
                List<Future<Void>> futures = executor.invokeAll(tasks);
                for (Future<Void> future : futures) {
                    try {
                        future.get();
                    } catch (ExecutionException exception) {
                        log.error("批量项执行异常 run={}", run.getId(), exception.getCause());
                    }
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new ToolException("批量任务被中断");
            }
        }

        if (succeeded.get() == 0) {
            throw new ToolException("全部图片处理失败");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("succeeded", succeeded.get());
        result.put("failed", failed.get());
        return result;
    }

    /**
     * 单张图片的处理单元，在线程池里并发执行。取消后已排队的图片直接返回，
     * 正在执行的图片由管线在每一步前检查任务状态。
     */
    private void processItem(ToolRun run, BatchItem item, int index, int total, String steps,
                             List<BatchOperation> operations, List<String> formats,
                             AtomicInteger succeeded, AtomicInteger failed,
                             AtomicInteger completed, AtomicBoolean canceled) {
        if (canceled.get()) {
            return;
        }
        try {
            runs.report(run.getId(), percentOf(completed.get(), total),
                    "第 " + (index + 1) + "/" + total + " 张：" + steps, null);
        } catch (IllegalStateException ended) {
            // 排队期间任务已被取消或结束
            canceled.set(true);
            return;
        }

        items.markRunning(item.getId());
        boolean finished = false;
        try {
            byte[] input = read(item.getAssetId(), run.getUserId());
            byte[] output = pipeline.apply(input, operations,
                    () -> runs.load(run.getId()).getStatus() == RunStatus.running);
            List<Map<String, Object>> outputs = store(run.getUserId(), output, formats);
            items.markSucceeded(item.getId(), outputs);
            succeeded.incrementAndGet();
            finished = true;
        } catch (BatchCanceledException canceledItem) {
            // 任务已被用户取消：当前项保持 running，整批不再继续
            canceled.set(true);
        } catch (RuntimeException exception) {
            log.warn("批量处理单张失败 run={} item={}", run.getId(), item.getId(), exception);
            items.markFailed(item.getId(), message(exception));
            failed.incrementAndGet();
            finished = true;
        } finally {
            int done = completed.incrementAndGet();
            if (finished) {
                reportCompleted(run, done, total, steps);
            }
        }
    }

    /** 取消与完成竞争时任务可能已进入终态，此时不再上报进度。 */
    private void reportCompleted(ToolRun run, int completed, int total, String steps) {
        try {
            runs.report(run.getId(), percentOf(completed, total),
                    "已完成 " + completed + "/" + total + " 张：" + steps, null);
        } catch (IllegalStateException ignored) {
            // 任务已结束
        }
    }

    private static int percentOf(int completed, int total) {
        return 5 + Math.round(completed * 90f / total);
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
