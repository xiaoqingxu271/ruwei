package com.lc.aiphotoediting.batch;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 批量项的创建与状态流转；只由创建接口和批量处理器调用。 */
@Service
public class BatchItemService {

    private static final int MAX_ERROR_LENGTH = 500;

    private final BatchItemRepository items;

    public BatchItemService(BatchItemRepository items) {
        this.items = items;
    }

    @Transactional
    public void createAll(UUID runId, List<UUID> assetIds) {
        List<BatchItem> created = new ArrayList<>(assetIds.size());
        for (int index = 0; index < assetIds.size(); index++) {
            created.add(new BatchItem(runId, assetIds.get(index), index));
        }
        items.saveAll(created);
    }

    @Transactional(readOnly = true)
    public List<BatchItem> itemsOf(UUID runId) {
        return items.findByRunIdOrderByPositionAsc(runId);
    }

    /** 列表页一次取回多个任务的逐项记录，避免按任务循环查询。 */
    @Transactional(readOnly = true)
    public List<BatchItem> itemsOfRuns(Collection<UUID> runIds) {
        if (runIds == null || runIds.isEmpty()) {
            return List.of();
        }
        return items.findByRunIdInOrderByPositionAsc(runIds);
    }

    @Transactional
    public void markRunning(UUID itemId) {
        require(itemId).start(Instant.now());
    }

    @Transactional
    public void markSucceeded(UUID itemId, List<Map<String, Object>> outputs) {
        require(itemId).succeed(outputs, Instant.now());
    }

    @Transactional
    public void markFailed(UUID itemId, String reason) {
        String message = reason == null || reason.isBlank() ? "处理失败" : reason;
        if (message.length() > MAX_ERROR_LENGTH) {
            message = message.substring(0, MAX_ERROR_LENGTH);
        }
        require(itemId).fail(message, Instant.now());
    }

    private BatchItem require(UUID itemId) {
        return items.findById(itemId)
                .orElseThrow(() -> new IllegalStateException("批量项不存在：" + itemId));
    }
}
