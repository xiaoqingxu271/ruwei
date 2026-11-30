package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.run.RunNotFoundException;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.common.ExportRejectedException;
import com.lc.aiphotoediting.storage.StorageException;
import com.lc.aiphotoediting.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 批量结果打包：先校验并生成清单，再由控制器设置响应头后流式写出，
 * 产物不在内存里拼整包。总大小在准备阶段先按素材元数据预检。
 */
@Service
public class BatchExportService {

    private static final Logger log = LoggerFactory.getLogger(BatchExportService.class);
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final int BUFFER_BYTES = 64 * 1024;

    public record FileEntry(String name, String storageKey, int sizeBytes) {
    }

    public record BatchExport(String filename, List<FileEntry> files,
                              byte[] manifest, long totalBytes) {
    }

    private final ToolRunService runs;
    private final BatchItemService items;
    private final AssetService assets;
    private final StorageService storage;
    private final ObjectMapper objectMapper;
    private final long maxBytes;

    public BatchExportService(ToolRunService runs, BatchItemService items,
                              AssetService assets, StorageService storage,
                              ObjectMapper objectMapper,
                              @Value("${app.export.batch-max-bytes:536870912}") long maxBytes) {
        this.runs = runs;
        this.items = items;
        this.assets = assets;
        this.storage = storage;
        this.objectMapper = objectMapper;
        this.maxBytes = maxBytes;
    }

    @Transactional(readOnly = true)
    public BatchExport prepare(UUID userId, UUID runId) {
        ToolRun run = runs.get(runId, userId);
        if (!BatchTools.TOOL.equals(run.getTool())) {
            throw new RunNotFoundException();
        }
        if (!run.getStatus().isTerminal()) {
            throw new ExportRejectedException("任务尚未完成，无法导出");
        }

        List<BatchItem> batchItems = items.itemsOf(runId);
        Set<UUID> outputIds = new LinkedHashSet<>();
        for (BatchItem item : batchItems) {
            if (item.getStatus() == BatchItemStatus.succeeded) {
                outputIds.addAll(BatchOutputs.assetIds(item));
            }
        }
        Map<UUID, Asset> byId = assets.findAllForUser(outputIds, userId).stream()
                .collect(Collectors.toMap(Asset::getId, Function.identity()));

        List<FileEntry> files = new ArrayList<>();
        List<Map<String, Object>> manifestItems = new ArrayList<>(batchItems.size());
        long total = 0;
        for (BatchItem item : batchItems) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("source_asset_id", item.getAssetId().toString());
            entry.put("status", item.getStatus().name());
            entry.put("error", item.getError());

            List<Map<String, Object>> outputs = new ArrayList<>();
            if (item.getStatus() == BatchItemStatus.succeeded) {
                for (Map<String, Object> output : item.getOutputs()) {
                    UUID assetId = BatchOutputs.assetId(output);
                    Asset asset = assetId == null ? null : byId.get(assetId);
                    if (asset == null) {
                        continue;
                    }
                    String format = String.valueOf(output.get("format"));
                    String name = "images/%02d-%s-%s.%s".formatted(
                            item.getPosition() + 1,
                            item.getAssetId().toString().substring(0, 8),
                            format, format);
                    files.add(new FileEntry(name, asset.getStorageKey(), asset.getSizeBytes()));
                    total += asset.getSizeBytes();

                    Map<String, Object> produced = new LinkedHashMap<>();
                    produced.put("file", name);
                    produced.put("asset_id", assetId.toString());
                    produced.put("format", format);
                    outputs.add(produced);
                }
            }
            entry.put("outputs", outputs);
            manifestItems.add(entry);
        }

        if (files.isEmpty()) {
            throw new ExportRejectedException("没有可导出的图片");
        }
        if (total > maxBytes) {
            throw new ExportRejectedException("导出内容过大，请分批导出");
        }

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("batch_id", run.getId().toString());
        manifest.put("created_at", run.getCreatedAt() == null
                ? null : run.getCreatedAt().toString());
        manifest.put("operations", run.getParams().getOrDefault("operations", List.of()));
        manifest.put("formats", run.getParams().getOrDefault("formats", List.of()));
        manifest.put("items", manifestItems);

        return new BatchExport(
                "batch-" + DAY.format(Instant.now()) + ".zip",
                List.copyOf(files),
                objectMapper.writeValueAsBytes(manifest),
                total);
    }

    public void write(BatchExport export, OutputStream output) {
        try {
            ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8);
            long written = 0;
            for (FileEntry file : export.files()) {
                zip.putNextEntry(new ZipEntry(file.name()));
                try (InputStream input = storage.get(file.storageKey())) {
                    byte[] buffer = new byte[BUFFER_BYTES];
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        written += read;
                        if (written > maxBytes) {
                            throw new ExportRejectedException("导出内容过大，请分批导出");
                        }
                        zip.write(buffer, 0, read);
                    }
                }
                zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(export.manifest());
            zip.closeEntry();
            zip.finish();
            zip.flush();
        } catch (ExportRejectedException exception) {
            // 响应头已发送，无法再换成 4xx；只能中止流并让浏览器把下载标记为失败
            log.debug("批量导出超过上限，中止流：{}", export.filename());
            throw exception;
        } catch (IOException exception) {
            // 客户端断开或对象读取失败都表现为写流异常，靠 debug 日志区分原因
            log.debug("批量导出流中断：{}", export.filename(), exception);
            throw new StorageException("导出打包失败", exception);
        }
    }
}
