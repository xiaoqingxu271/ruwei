package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.session.ExportRejectedException;
import com.lc.aiphotoediting.storage.StorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BatchExportServiceTest {

    private final UUID userId = UUID.randomUUID();
    private final UUID runId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();

    @Mock
    private ToolRunService runs;

    @Mock
    private BatchItemService items;

    @Mock
    private AssetService assets;

    @Mock
    private StorageService storage;

    @Mock
    private ToolRun run;

    @Test
    void rejectsWhileTheBatchIsStillRunning() {
        when(runs.get(runId, userId)).thenReturn(run);
        when(run.getTool()).thenReturn(BatchTools.TOOL);
        when(run.getStatus()).thenReturn(RunStatus.running);

        assertThatThrownBy(() -> service(Long.MAX_VALUE).prepare(userId, runId))
                .isInstanceOf(ExportRejectedException.class)
                .hasMessageContaining("尚未完成");
    }

    @Test
    void rejectsWhenNoImageSucceeded() {
        when(runs.get(runId, userId)).thenReturn(run);
        when(run.getTool()).thenReturn(BatchTools.TOOL);
        when(run.getStatus()).thenReturn(RunStatus.failed);
        when(items.itemsOf(runId)).thenReturn(List.of(failedItem()));

        assertThatThrownBy(() -> service(Long.MAX_VALUE).prepare(userId, runId))
                .isInstanceOf(ExportRejectedException.class)
                .hasMessageContaining("没有可导出");
    }

    @Test
    void rejectsWhenOutputsExceedTheBatchBudget() {
        prepareSucceededBatch();

        assertThatThrownBy(() -> service(10).prepare(userId, runId))
                .isInstanceOf(ExportRejectedException.class)
                .hasMessageContaining("过大");
    }

    @Test
    void archivesSucceededOutputsAndManifestWithFailures() throws IOException {
        prepareSucceededBatch();
        when(run.getId()).thenReturn(runId);
        when(run.getParams()).thenReturn(Map.of(
                "operations", List.of(Map.of("tool", "remove_background", "params", Map.of())),
                "formats", List.of("png", "jpg")));
        when(run.getCreatedAt()).thenReturn(Instant.parse("2026-11-30T00:00:00Z"));
        BatchItem failed = failedItem();
        when(items.itemsOf(runId)).thenReturn(List.of(succeededItem(), failed));

        BatchExportService.BatchExport export = service(Long.MAX_VALUE).prepare(userId, runId);
        assertThat(export.filename()).startsWith("batch-").endsWith(".zip");
        assertThat(export.files()).hasSize(2);

        when(storage.get("out.png")).thenReturn(new ByteArrayInputStream(new byte[8]));
        when(storage.get("out.jpg")).thenReturn(new ByteArrayInputStream(new byte[8]));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        service(Long.MAX_VALUE).write(export, output);

        Map<String, byte[]> entries = unzip(output.toByteArray());
        assertThat(entries).containsKeys(
                "images/01-" + shortId(sourceId) + "-png.png",
                "images/01-" + shortId(sourceId) + "-jpg.jpg",
                "manifest.json");
        String manifest = new String(entries.get("manifest.json"), StandardCharsets.UTF_8);
        assertThat(manifest).contains("\"batch_id\":\"" + runId + "\"")
                .contains("\"status\":\"failed\"")
                .contains("单张失败");
    }

    private BatchExportService service(long maxBytes) {
        return new BatchExportService(runs, items, assets, storage,
                JsonMapper.builder().build(), maxBytes);
    }

    private void prepareSucceededBatch() {
        when(runs.get(runId, userId)).thenReturn(run);
        when(run.getTool()).thenReturn(BatchTools.TOOL);
        when(run.getStatus()).thenReturn(RunStatus.succeeded);
        when(items.itemsOf(runId)).thenReturn(List.of(succeededItem()));

        Asset png = outputAsset("out.png", 8);
        Asset jpg = outputAsset("out.jpg", 8);
        when(assets.findAllForUser(any(), any())).thenReturn(List.of(png, jpg));
    }

    private BatchItem succeededItem() {
        BatchItem item = new BatchItem(runId, sourceId, 0);
        ReflectionTestUtils.setField(item, "id", UUID.randomUUID());
        item.start(Instant.now());
        List<Map<String, Object>> outputs = List.of(
                Map.of("asset_id", "00000000-0000-0000-0000-000000000001", "format", "png"),
                Map.of("asset_id", "00000000-0000-0000-0000-000000000002", "format", "jpg"));
        item.succeed(outputs, Instant.now());
        return item;
    }

    private BatchItem failedItem() {
        BatchItem item = new BatchItem(runId, UUID.randomUUID(), 1);
        ReflectionTestUtils.setField(item, "id", UUID.randomUUID());
        item.start(Instant.now());
        item.fail("单张失败", Instant.now());
        return item;
    }

    private Asset outputAsset(String key, int size) {
        Asset asset = mock(Asset.class);
        when(asset.getId()).thenReturn(UUID.fromString(
                "out.png".equals(key)
                        ? "00000000-0000-0000-0000-000000000001"
                        : "00000000-0000-0000-0000-000000000002"));
        when(asset.getStorageKey()).thenReturn(key);
        when(asset.getSizeBytes()).thenReturn(size);
        return asset;
    }

    private static Map<String, byte[]> unzip(byte[] data) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries.put(entry.getName(), zip.readAllBytes());
            }
        }
        return entries;
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }
}
