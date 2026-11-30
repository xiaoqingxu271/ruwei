package com.lc.aiphotoediting.common;

/** 导出请求无法满足（未完成、无产物、超过大小上限）。 */

public class ExportRejectedException extends RuntimeException {

    public ExportRejectedException(String message) {
        super(message);
    }
}
