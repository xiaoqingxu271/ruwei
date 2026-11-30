package com.lc.aiphotoediting.batch;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 从 batch_items.outputs JSON 读取产物 id；非法或缺失的条目直接跳过。 */
final class BatchOutputs {

    private BatchOutputs() {
    }

    static List<UUID> assetIds(BatchItem item) {
        List<UUID> ids = new ArrayList<>(item.getOutputs().size());
        for (Map<String, Object> output : item.getOutputs()) {
            UUID id = assetId(output);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    static UUID assetId(Map<String, Object> output) {
        Object raw = output.get("asset_id");
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw.toString());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
