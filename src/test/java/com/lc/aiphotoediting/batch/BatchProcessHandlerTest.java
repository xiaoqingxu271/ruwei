package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.config.ImageWorkGuard;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.storage.StorageService;
import com.lc.aiphotoediting.tool.ToolException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BatchProcessHandlerTest {

    private final UUID userId = UUID.randomUUID();
    private final UUID runId = UUID.randomUUID();
    private final UUID firstAsset = UUID.randomUUID();
    private final UUID secondAsset = UUID.randomUUID();

    @Mock
    private ToolRunService runs;

    @Mock
    private BatchItemService items;

    @Mock
    private AssetService assets;

    @Mock
    private StorageService storage;

    @Mock
    private BatchPipeline pipeline;

    @Mock
    private ToolRun run;

    @Test
    void continuesWithTheNextImageWhenOneFails() {
        BatchItem first = item(firstAsset, 0);
        BatchItem second = item(secondAsset, 1);
        prepareRun(List.of("png"));
        Asset firstSource = asset("a.png");
        Asset secondSource = asset("b.png");
        when(items.itemsOf(runId)).thenReturn(List.of(first, second));
        when(assets.findForUser(firstAsset, userId)).thenReturn(Optional.of(firstSource));
        when(assets.findForUser(secondAsset, userId)).thenReturn(Optional.of(secondSource));
        when(storage.get("a.png")).thenThrow(new IllegalStateException("读取失败"));
        when(storage.get("b.png")).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(pipeline.apply(any(), any(), any())).thenReturn(BatchPipelineTest.png(10, 10));
        Asset produced = produced();
        when(assets.createGenerated(eq(userId), any(), eq(AssetKind.export), eq(AssetSource.tool)))
                .thenReturn(produced);

        Map<String, Object> result = handler().execute(run);

        verify(items).markFailed(eq(first.getId()), contains("读取失败"));
        verify(items).markSucceeded(eq(second.getId()), any());
        assertThat(result).containsEntry("succeeded", 1).containsEntry("failed", 1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void writesOneAssetPerRequestedFormat() {
        BatchItem item = item(firstAsset, 0);
        prepareRun(List.of("png", "jpg"));
        Asset source = asset("a.png");
        when(items.itemsOf(runId)).thenReturn(List.of(item));
        when(assets.findForUser(firstAsset, userId)).thenReturn(Optional.of(source));
        when(storage.get("a.png")).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(pipeline.apply(any(), any(), any())).thenReturn(BatchPipelineTest.png(10, 10));
        Asset produced = produced();
        when(assets.createGenerated(eq(userId), any(), eq(AssetKind.export), eq(AssetSource.tool)))
                .thenReturn(produced);

        handler().execute(run);

        ArgumentCaptor<List<Map<String, Object>>> outputs = ArgumentCaptor.forClass(List.class);
        verify(items).markSucceeded(eq(item.getId()), outputs.capture());
        assertThat(outputs.getValue()).hasSize(2);
        assertThat(outputs.getValue()).extracting(entry -> entry.get("format"))
                .containsExactly("png", "jpg");
    }

    @Test
    void skipsItemsAlreadySucceededAfterRecovery() {
        BatchItem done = item(firstAsset, 0);
        done.start(Instant.now());
        done.succeed(List.of(Map.of("asset_id", UUID.randomUUID().toString(), "format", "png")),
                Instant.now());
        BatchItem pending = item(secondAsset, 1);
        prepareRun(List.of("png"));
        Asset source = asset("b.png");
        when(items.itemsOf(runId)).thenReturn(List.of(done, pending));
        when(assets.findForUser(secondAsset, userId)).thenReturn(Optional.of(source));
        when(storage.get("b.png")).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(pipeline.apply(any(), any(), any())).thenReturn(BatchPipelineTest.png(10, 10));
        Asset produced = produced();
        when(assets.createGenerated(eq(userId), any(), eq(AssetKind.export), eq(AssetSource.tool)))
                .thenReturn(produced);

        Map<String, Object> result = handler().execute(run);

        verify(pipeline, times(1)).apply(any(), any(), any());
        verify(items, never()).markRunning(done.getId());
        verify(items, times(1)).markSucceeded(eq(pending.getId()), any());
        assertThat(result).containsEntry("succeeded", 2).containsEntry("failed", 0);
    }

    @Test
    void countsPreviouslyFailedItemsInsteadOfCrashingOnRecovery() {
        BatchItem failed = item(firstAsset, 0);
        failed.start(Instant.now());
        failed.fail("单张失败", Instant.now());
        BatchItem pending = item(secondAsset, 1);
        prepareRun(List.of("png"));
        Asset source = asset("b.png");
        when(items.itemsOf(runId)).thenReturn(List.of(failed, pending));
        when(assets.findForUser(secondAsset, userId)).thenReturn(Optional.of(source));
        when(storage.get("b.png")).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(pipeline.apply(any(), any(), any())).thenReturn(BatchPipelineTest.png(10, 10));
        Asset produced = produced();
        when(assets.createGenerated(eq(userId), any(), eq(AssetKind.export), eq(AssetSource.tool)))
                .thenReturn(produced);

        Map<String, Object> result = handler().execute(run);

        verify(items, never()).markRunning(failed.getId());
        verify(items, never()).markFailed(eq(failed.getId()), any());
        verify(items).markSucceeded(eq(pending.getId()), any());
        assertThat(result).containsEntry("succeeded", 1).containsEntry("failed", 1);
    }

    @Test
    void processesImagesInParallel() throws Exception {
        BatchItem first = item(firstAsset, 0);
        BatchItem second = item(secondAsset, 1);
        prepareRun(List.of("png"));
        Asset firstSource = asset("a.png");
        Asset secondSource = asset("b.png");
        when(items.itemsOf(runId)).thenReturn(List.of(first, second));
        when(assets.findForUser(firstAsset, userId)).thenReturn(Optional.of(firstSource));
        when(assets.findForUser(secondAsset, userId)).thenReturn(Optional.of(secondSource));
        when(storage.get("a.png")).thenReturn(new ByteArrayInputStream(new byte[]{1}));
        when(storage.get("b.png")).thenReturn(new ByteArrayInputStream(new byte[]{2}));
        Asset produced = produced();
        when(assets.createGenerated(eq(userId), any(), eq(AssetKind.export), eq(AssetSource.tool)))
                .thenReturn(produced);

        CountDownLatch bothStarted = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        when(pipeline.apply(any(), any(), any())).thenAnswer(invocation -> {
            bothStarted.countDown();
            release.await(2, TimeUnit.SECONDS);
            return BatchPipelineTest.png(10, 10);
        });

        var driver = Executors.newSingleThreadExecutor();
        try {
            Future<Map<String, Object>> future = driver.submit(() -> handler(2).execute(run));
            try {
                assertThat(bothStarted.await(1, TimeUnit.SECONDS))
                        .as("两张图应该同时进入处理")
                        .isTrue();
            } finally {
                release.countDown();
            }
            Map<String, Object> result = future.get(5, TimeUnit.SECONDS);
            assertThat(result).containsEntry("succeeded", 2).containsEntry("failed", 0);
        } finally {
            driver.shutdownNow();
        }
    }

    @Test
    void reportsTheStepNamesInProgress() {
        BatchItem item = item(firstAsset, 0);
        prepareRun(List.of("png"));
        when(items.itemsOf(runId)).thenReturn(List.of(item));
        when(assets.findForUser(firstAsset, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler().execute(run)).isInstanceOf(ToolException.class);

        verify(runs).report(runId, 5, "第 1/1 张：调色", null);
    }

    @Test
    void stopsTheBatchWhenTheUserCancels() {
        BatchItem first = item(firstAsset, 0);
        BatchItem second = item(secondAsset, 1);
        prepareRun(List.of("png"));
        Asset source = asset("a.png");
        when(items.itemsOf(runId)).thenReturn(List.of(first, second));
        when(assets.findForUser(firstAsset, userId)).thenReturn(Optional.of(source));
        when(storage.get("a.png")).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(pipeline.apply(any(), any(), any())).thenThrow(new BatchCanceledException());

        assertThatThrownBy(() -> handler().execute(run)).isInstanceOf(ToolException.class);

        verify(items, never()).markFailed(any(), any());
        verify(items, never()).markRunning(second.getId());
        verify(pipeline, times(1)).apply(any(), any(), any());
    }

    @Test
    void failsTheRunWhenEveryImageFails() {
        BatchItem item = item(firstAsset, 0);
        prepareRun(List.of("png"));
        when(items.itemsOf(runId)).thenReturn(List.of(item));
        when(assets.findForUser(firstAsset, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler().execute(run))
                .isInstanceOf(ToolException.class)
                .hasMessageContaining("全部");
        verify(items).markFailed(eq(item.getId()), contains("图片不存在"));
    }

    private BatchProcessHandler handler() {
        return handler(1);
    }

    private BatchProcessHandler handler(int concurrency) {
        return new BatchProcessHandler(runs, items, assets, storage, pipeline,
                new ImageWorkGuard(), concurrency);
    }

    private void prepareRun(List<String> formats) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("asset_ids", List.of(firstAsset.toString(), secondAsset.toString()));
        params.put("operations", List.of(Map.of("tool", "adjust_image", "params", Map.of())));
        params.put("formats", formats);
        when(run.getId()).thenReturn(runId);
        when(run.getUserId()).thenReturn(userId);
        when(run.getParams()).thenReturn(params);
    }

    private BatchItem item(UUID assetId, int position) {
        BatchItem item = new BatchItem(runId, assetId, position);
        ReflectionTestUtils.setField(item, "id", UUID.randomUUID());
        return item;
    }

    private Asset asset(String key) {
        Asset asset = mock(Asset.class);
        when(asset.getStorageKey()).thenReturn(key);
        return asset;
    }

    private Asset produced() {
        Asset asset = mock(Asset.class);
        when(asset.getId()).thenReturn(UUID.randomUUID());
        return asset;
    }
}
