package com.lc.aiphotoediting.pixels;

import java.util.Map;

/**
 * 十一项调色参数。缺省为 0，取值 −1..1，晕影为 0..1。
 */
public record AdjustParams(
        double brightness,
        double contrast,
        double highlights,
        double shadows,
        double temperature,
        double tint,
        double saturation,
        double vibrance,
        double sharpness,
        double clarity,
        double vignette
) {

    public static AdjustParams from(Map<String, Object> params) {
        return new AdjustParams(
                number(params, "brightness", -1, 1),
                number(params, "contrast", -1, 1),
                number(params, "highlights", -1, 1),
                number(params, "shadows", -1, 1),
                number(params, "temperature", -1, 1),
                number(params, "tint", -1, 1),
                number(params, "saturation", -1, 1),
                number(params, "vibrance", -1, 1),
                number(params, "sharpness", -1, 1),
                number(params, "clarity", -1, 1),
                number(params, "vignette", 0, 1));
    }

    public boolean isNeutral() {
        return brightness == 0 && contrast == 0 && highlights == 0 && shadows == 0
                && temperature == 0 && tint == 0 && saturation == 0 && vibrance == 0
                && sharpness == 0 && clarity == 0 && vignette == 0;
    }

    private static double number(Map<String, Object> params, String key, double min, double max) {
        Object raw = params.get(key);
        double value;
        if (raw instanceof Number number) {
            value = number.doubleValue();
        } else if (raw instanceof String text) {
            try {
                value = Double.parseDouble(text.strip());
            } catch (NumberFormatException exception) {
                value = 0;
            }
        } else {
            value = 0;
        }
        return Math.max(min, Math.min(max, value));
    }
}
