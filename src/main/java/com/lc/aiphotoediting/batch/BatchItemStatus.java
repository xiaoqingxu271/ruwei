package com.lc.aiphotoediting.batch;

/** 逐项状态，取值小写并直接作为 JSON 值，与前端 BatchItem 契约一致。 */
public enum BatchItemStatus {
    pending,
    running,
    succeeded,
    failed
}
