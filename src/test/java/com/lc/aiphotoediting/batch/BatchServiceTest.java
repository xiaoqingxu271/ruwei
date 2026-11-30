package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetNotFoundException;
import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.queue.RunQueue;
import com.lc.aiphotoediting.run.RunQuotaService;
import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.run.ToolRunService;
import com.lc.aiphotoediting.tool.ToolParamException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BatchServiceTest {

    private final UUID userId = UUID.randomUUID();

    @Mock
    private ToolRunService runs;

    @Mock
    private BatchItemService items;

    @Mock
    private AssetService assets;

    @Mock
    private RunQueue queue;

    @Mock
    private RunQuotaService quota;

    @Mock
    private Asset asset;

    @Test
    void rejectsDuplicateImages() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> service().create(userId,
                input(List.of(id, id), List.of(op(BatchTools.REMOVE_BACKGROUND, Map.of())),
                        List.of("png"))))
                .isInstanceOf(ToolParamException.class)
                .hasMessageContaining("重复");
        verifyNoInteractions(queue);
    }

    @Test
    void rejectsMoreThanTwentyImages() {
        List<UUID> ids = java.util.stream.IntStream.range(0, 21)
                .mapToObj(index -> UUID.randomUUID()).toList();

        assertThatThrownBy(() -> service().create(userId,
                input(ids, List.of(op(BatchTools.REMOVE_BACKGROUND, Map.of())),
                        List.of("png"))))
                .isInstanceOf(ToolParamException.class)
                .hasMessageContaining("20");
    }

    @Test
    void rejectsToolsOutsideTheBatchWhitelist() {
        UUID id = UUID.randomUUID();
        when(assets.findForUser(id, userId)).thenReturn(Optional.of(asset));

        assertThatThrownBy(() -> service().create(userId,
                input(List.of(id), List.of(op("split_layers", Map.of())), List.of("png"))))
                .isInstanceOf(ToolParamException.class)
                .hasMessageContaining("不支持");
    }

    @Test
    void rejectsSessionOnlyParameters() {
        UUID id = UUID.randomUUID();
        when(assets.findForUser(id, userId)).thenReturn(Optional.of(asset));

        assertThatThrownBy(() -> service().create(userId,
                input(List.of(id), List.of(op(BatchTools.REMOVE_BACKGROUND,
                        Map.of("layer_id", "底图"))), List.of("png"))))
                .isInstanceOf(ToolParamException.class)
                .hasMessageContaining("批量");
    }

    @Test
    void rejectsAssetsOwnedByAnotherUser() {
        UUID id = UUID.randomUUID();
        when(assets.findForUser(id, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().create(userId,
                input(List.of(id), List.of(op(BatchTools.REMOVE_BACKGROUND, Map.of())),
                        List.of("png"))))
                .isInstanceOf(AssetNotFoundException.class);
    }

    @Test
    void rejectsDuplicateOperations() {
        UUID id = UUID.randomUUID();
        when(assets.findForUser(id, userId)).thenReturn(Optional.of(asset));

        assertThatThrownBy(() -> service().create(userId, input(
                List.of(id),
                List.of(op(BatchTools.REMOVE_BACKGROUND, Map.of()),
                        op(BatchTools.REMOVE_BACKGROUND, Map.of())),
                List.of("png"))))
                .isInstanceOf(ToolParamException.class)
                .hasMessageContaining("重复");
    }

    @Test
    void dropsNullParameterValuesInsteadOfFailingTheRunLater() {
        UUID id = UUID.randomUUID();
        when(assets.findForUser(id, userId)).thenReturn(Optional.of(asset));
        ToolRun run = org.mockito.Mockito.mock(ToolRun.class);
        when(run.getId()).thenReturn(UUID.randomUUID());
        when(runs.create(eq(userId), eq(null), eq(BatchTools.TOOL), any())).thenReturn(run);
        Map<String, Object> params = new java.util.LinkedHashMap<>();
        params.put("brightness", null);
        params.put("contrast", 0.2);

        service().create(userId, input(List.of(id),
                List.of(op(BatchTools.ADJUST_IMAGE, params)), List.of("png")));

        ArgumentCaptor<Map<String, Object>> captured = ArgumentCaptor.forClass(Map.class);
        verify(runs).create(eq(userId), eq(null), eq(BatchTools.TOOL), captured.capture());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> operations =
                (List<Map<String, Object>>) captured.getValue().get("operations");
        @SuppressWarnings("unchecked")
        Map<String, Object> normalized = (Map<String, Object>) operations.get(0).get("params");
        assertThat(normalized).containsEntry("contrast", 0.2).doesNotContainKey("brightness");
    }

    @Test
    void rejectsNullOperationElements() {
        UUID id = UUID.randomUUID();
        when(assets.findForUser(id, userId)).thenReturn(Optional.of(asset));

        assertThatThrownBy(() -> service().create(userId, input(List.of(id),
                java.util.Arrays.asList(op(BatchTools.REMOVE_BACKGROUND, Map.of()), null),
                List.of("png"))))
                .isInstanceOf(ToolParamException.class)
                .hasMessageContaining("格式");
    }

    @Test
    @SuppressWarnings("unchecked")
    void defaultsFormatsToPng() {
        UUID id = UUID.randomUUID();
        when(assets.findForUser(id, userId)).thenReturn(Optional.of(asset));
        ToolRun run = org.mockito.Mockito.mock(ToolRun.class);
        when(run.getId()).thenReturn(UUID.randomUUID());
        when(runs.create(eq(userId), eq(null), eq(BatchTools.TOOL), any())).thenReturn(run);

        service().create(userId, input(List.of(id),
                List.of(op(BatchTools.REMOVE_BACKGROUND, Map.of())), null));

        ArgumentCaptor<Map<String, Object>> captured = ArgumentCaptor.forClass(Map.class);
        verify(runs).create(eq(userId), eq(null), eq(BatchTools.TOOL), captured.capture());
        assertThat((List<String>) captured.getValue().get("formats")).containsExactly("png");
    }

    @Test
    void rejectsUnsupportedFormats() {
        UUID id = UUID.randomUUID();
        when(assets.findForUser(id, userId)).thenReturn(Optional.of(asset));

        assertThatThrownBy(() -> service().create(userId,
                input(List.of(id), List.of(op(BatchTools.REMOVE_BACKGROUND, Map.of())),
                        List.of("webp"))))
                .isInstanceOf(ToolParamException.class)
                .hasMessageContaining("PNG");
    }

    @Test
    @SuppressWarnings("unchecked")
    void storesNormalizedParamsAndCreatesItemsInOrder() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(assets.findForUser(first, userId)).thenReturn(Optional.of(asset));
        when(assets.findForUser(second, userId)).thenReturn(Optional.of(asset));

        ToolRun run = org.mockito.Mockito.mock(ToolRun.class);
        when(run.getId()).thenReturn(UUID.randomUUID());
        when(runs.create(eq(userId), eq(null), eq(BatchTools.TOOL), any()))
                .thenReturn(run);

        service().create(userId, input(
                List.of(first, second),
                List.of(op(BatchTools.REPLACE_BACKGROUND, Map.of(
                        "prompt", "浅木色桌面", "count", 3, "negative_prompt", "人"))),
                List.of("PNG", "jpg", "png")));

        ArgumentCaptor<Map<String, Object>> params = ArgumentCaptor.forClass(Map.class);
        verify(runs).create(eq(userId), eq(null), eq(BatchTools.TOOL), params.capture());
        assertThat((List<String>) params.getValue().get("asset_ids"))
                .containsExactly(first.toString(), second.toString());
        assertThat((List<String>) params.getValue().get("formats"))
                .containsExactly("png", "jpg");

        List<Map<String, Object>> operations =
                (List<Map<String, Object>>) params.getValue().get("operations");
        assertThat(operations).hasSize(1);
        Map<String, Object> stored = (Map<String, Object>) operations.get(0).get("params");
        assertThat(stored).containsEntry("prompt", "浅木色桌面")
                .containsEntry("negative_prompt", "人")
                // 批量每条只产一张，数量参数不接受
                .doesNotContainKey("count");

        verify(quota).check(userId);
        verify(items).createAll(run.getId(), List.of(first, second));
        verify(queue).enqueue(run.getId());
    }

    private BatchService service() {
        return new BatchService(runs, items, assets, queue, quota, new ToolRegistry());
    }

    private static BatchIn input(List<UUID> assetIds, List<BatchOperationIn> operations,
                                 List<String> formats) {
        return new BatchIn(assetIds, operations, formats);
    }

    private static BatchOperationIn op(String tool, Map<String, Object> params) {
        return new BatchOperationIn(tool, params);
    }
}
