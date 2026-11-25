package com.lc.aiphotoediting.canvas;

/**
 * 图层相对文档坐标的变换。旋转以图层中心为轴。
 */
public record Transform(double x, double y, double scaleX, double scaleY, double rotation) {

    public static Transform identity() {
        return new Transform(0, 0, 1, 1, 0);
    }
}
