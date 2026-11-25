package com.lc.aiphotoediting.session.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 点选与笔刷共用请求。坐标均为 0–1 归一化值；points 与 strokes 二选一。
 */
public record SelectionIn(
        @NotNull(message = "缺少修订号")
        Integer revision,

        List<PointIn> points,

        List<List<PointIn>> strokes,

        Double radius,

        Boolean append
) {

    public SelectionIn {
        append = Boolean.TRUE.equals(append);
    }

    public record PointIn(Double x, Double y) {
    }
}
