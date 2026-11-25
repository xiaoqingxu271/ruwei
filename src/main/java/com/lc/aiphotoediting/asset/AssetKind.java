package com.lc.aiphotoediting.asset;

/**
 * 取值刻意使用小写：同时作为数据库枚举值和 JSON 字段值，与前端契约一致。
 */
public enum AssetKind {
    original,
    generated,
    subject,
    background,
    mask,
    marketing,
    export
}
