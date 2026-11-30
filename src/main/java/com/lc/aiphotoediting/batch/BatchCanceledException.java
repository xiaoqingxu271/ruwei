package com.lc.aiphotoediting.batch;

/**
 * 批量任务在步骤之间发现已被取消。处理器捕获后停止后续图片，
 * 不把当前项标记为失败；任务的 canceled 终态由取消请求写入。
 */
class BatchCanceledException extends RuntimeException {

    BatchCanceledException() {
        super("批量任务已取消");
    }
}
