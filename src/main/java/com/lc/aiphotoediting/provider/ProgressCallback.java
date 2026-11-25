package com.lc.aiphotoediting.provider;

/**
 * 图片生成进度回调。实现方负责把进度写入任务状态并推送 SSE。
 */
@FunctionalInterface
public interface ProgressCallback {

    ProgressCallback NONE = (percent, stage) -> {
    };

    /**
     * @param percent 0–100
     * @param stage   中文阶段描述
     */
    void report(int percent, String stage);

    static ProgressCallback orNone(ProgressCallback callback) {
        return callback == null ? NONE : callback;
    }
}
