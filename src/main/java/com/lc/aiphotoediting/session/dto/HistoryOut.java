package com.lc.aiphotoediting.session.dto;

import com.lc.aiphotoediting.session.EditHistory;

import java.time.Instant;
import java.util.Map;

public record HistoryOut(
        int seq,
        String action,
        Map<String, Object> params,
        Map<String, Object> result,
        Instant createdAt
) {

    public static HistoryOut from(EditHistory entry) {
        return new HistoryOut(
                entry.getSeq(),
                entry.getAction(),
                entry.getParams(),
                entry.getResult(),
                entry.getCreatedAt());
    }
}
