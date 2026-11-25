package com.lc.aiphotoediting.run;

/**
 * 任务状态。取值小写，同时作为数据库值与 JSON 字段值，与前端契约一致。
 * 只允许单向流转：queued → running → succeeded / failed / canceled。
 */
public enum RunStatus {
    queued,
    running,
    succeeded,
    failed,
    canceled;

    public boolean isTerminal() {
        return this == succeeded || this == failed || this == canceled;
    }
}
