package com.lc.aiphotoediting.canvas;

/**
 * 归一化裁剪框，取值 0–1，相对当前画布。
 */
public record CropRect(double x, double y, double width, double height) {
}
