package com.lc.aiphotoediting.session;

/**
 * 打包完成的导出结果，由 Controller 直接写入响应体。
 */
public record PackedExport(byte[] data, String fileName) {
}
