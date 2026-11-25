package com.lc.aiphotoediting.ratio;

/**
 * 比例相关的纯函数，供生成、扩图、批量导出与前端展示共用。
 */
public final class Ratios {

    public static final int MIN_EDIT_EDGE = 512;
    public static final int MAX_EDIT_EDGE = 2048;

    private Ratios() {
    }

    public static int[] sizeOf(Ratio ratio) {
        return new int[]{ratio.width(), ratio.height()};
    }

    /**
     * 刚好包住原图的目标比例画幅，扩图时主体不必被裁切。
     */
    public static int[] coverSize(int width, int height, Ratio ratio) {
        int[] parts = ratio.parts();
        int rw = parts[0];
        int rh = parts[1];
        if ((long) width * rh >= (long) height * rw) {
            return new int[]{width, Math.max(1, (int) ((long) width * rh / rw))};
        }
        return new int[]{Math.max(1, (int) ((long) height * rw / rh)), height};
    }

    public static boolean matchesRatio(int width, int height, Ratio ratio) {
        int[] parts = ratio.parts();
        return (long) width * parts[1] == (long) height * parts[0];
    }

    /**
     * 先按固定交付尺寸匹配，再按约分后的比例匹配。
     */
    public static Ratio ratioOf(int width, int height) {
        for (Ratio ratio : Ratio.values()) {
            if (width == ratio.width() && height == ratio.height()) {
                return ratio;
            }
        }
        for (Ratio ratio : Ratio.values()) {
            if (matchesRatio(width, height, ratio)) {
                return ratio;
            }
        }
        return null;
    }

    /**
     * 编辑接口要求短边不小于 512、长边不大于 2048；保持比例缩放。
     */
    public static int[] fitEditSize(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("画幅宽高必须为正数");
        }

        double scale = Math.max((double) MIN_EDIT_EDGE / Math.min(width, height), 1);
        int scaledWidth = (int) (width * scale);
        int scaledHeight = (int) (height * scale);

        int longEdge = Math.max(scaledWidth, scaledHeight);
        if (longEdge > MAX_EDIT_EDGE) {
            if (scaledWidth >= scaledHeight) {
                scaledHeight = (int) Math.round((double) scaledHeight * MAX_EDIT_EDGE / scaledWidth);
                scaledWidth = MAX_EDIT_EDGE;
            } else {
                scaledWidth = (int) Math.round((double) scaledWidth * MAX_EDIT_EDGE / scaledHeight);
                scaledHeight = MAX_EDIT_EDGE;
            }
        }

        return new int[]{
                Math.max(MIN_EDIT_EDGE, scaledWidth),
                Math.max(MIN_EDIT_EDGE, scaledHeight)
        };
    }

    public static int[] scaledEditSize(int width, int height, int scale) {
        if (scale < 1) {
            throw new IllegalArgumentException("放大倍数至少为 1");
        }
        return fitEditSize(width * scale, height * scale);
    }
}
