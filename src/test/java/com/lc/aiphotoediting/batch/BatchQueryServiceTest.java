package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.batch.dto.BatchOut;
import com.lc.aiphotoediting.run.RunStatus;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.storage.StorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BatchQueryServiceTest {

    private final UUID userId = UUID.randomUUID();
    private final UUID firstRun = UUID.randomUUID();
    private final UUID secondRun = UUID.randomUUID();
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

    @Test
    void loadsItemsAndAssetsOnceForTheWholeList() {
        ToolRun first = run(firstRun);
        ToolRun second = run(secondRun);
        Asset firstSource = asset(firstAsset);
        Asset secondSource = asset(secondAsset);
        when(runs.recentForUserByTool(userId, BatchTools.TOOL, 20))
                .thenReturn(List.of(first, second));
        when(items.itemsOfRuns(List.of(firstRun, secondRun))).thenReturn(List.of(
                new BatchItem(firstRun, firstAsset, 0),
                new BatchItem(secondRun, secondAsset, 0)));
        when(assets.findAllForUser(anyCollection(), eq(userId)))
                .thenReturn(List.of(firstSource, secondSource));

        List<BatchOut> result = service().list(userId, 20);

        assertThat(result).extracting(out -> out.run().id())
                .containsExactly(firstRun, secondRun);
        assertThat(result).allSatisfy(out -> assertThat(out.items()).hasSize(1));
        verify(items).itemsOfRuns(List.of(firstRun, secondRun));
        verify(assets).findAllForUser(anyCollection(), eq(userId));
    }

    private BatchQueryService service() {
        return new BatchQueryService(runs, items, assets, storage);
    }

    private ToolRun run(UUID id) {
        ToolRun run = mock(ToolRun.class);
        when(run.getId()).thenReturn(id);
        when(run.getTool()).thenReturn(BatchTools.TOOL);
        when(run.getStatus()).thenReturn(RunStatus.running);
        when(run.getParams()).thenReturn(Map.of());
        when(run.getResult()).thenReturn(Map.of());
        when(run.getCreatedAt()).thenReturn(Instant.now());
        return run;
    }

    private Asset asset(UUID id) {
        Asset asset = mock(Asset.class);
        when(asset.getId()).thenReturn(id);
        return asset;
    }
}
