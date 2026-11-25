package com.lc.aiphotoediting.ratio;

/**
 * 画幅比例。每种比例对应一个与交付尺寸对齐的固定像素尺寸，避免生成后再次重采样。
 */
public enum Ratio {
    square("1:1", 1080, 1080),
    portrait4x5("4:5", 1080, 1350),
    portrait3x4("3:4", 1080, 1440),
    vertical9x16("9:16", 1080, 1920),
    landscape16x9("16:9", 1920, 1080);

    private final String value;
    private final int width;
    private final int height;

    Ratio(String value, int width, int height) {
        this.value = value;
        this.width = width;
        this.height = height;
    }

    public String value() {
        return value;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int[] parts() {
        int colon = value.indexOf(':');
        return new int[]{
                Integer.parseInt(value.substring(0, colon)),
                Integer.parseInt(value.substring(colon + 1))
        };
    }

    public static Ratio fromValue(String value) {
        if (value != null) {
            String normalized = value.strip();
            for (Ratio ratio : values()) {
                if (ratio.value.equals(normalized)) {
                    return ratio;
                }
            }
        }
        throw new IllegalArgumentException("不支持的画幅比例：" + value);
    }

    @Override
    public String toString() {
        return value;
    }
}
