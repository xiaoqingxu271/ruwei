package com.lc.aiphotoediting.ratio;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RatiosTest {

    @Test
    void fixedSizesMatchDeliveryTargets() {
        assertThat(Ratios.sizeOf(Ratio.square)).containsExactly(1080, 1080);
        assertThat(Ratios.sizeOf(Ratio.portrait4x5)).containsExactly(1080, 1350);
        assertThat(Ratios.sizeOf(Ratio.portrait3x4)).containsExactly(1080, 1440);
        assertThat(Ratios.sizeOf(Ratio.vertical9x16)).containsExactly(1080, 1920);
        assertThat(Ratios.sizeOf(Ratio.landscape16x9)).containsExactly(1920, 1080);
    }

    @Test
    void parsesRatioValues() {
        assertThat(Ratio.fromValue("1:1")).isEqualTo(Ratio.square);
        assertThat(Ratio.fromValue(" 4:5 ")).isEqualTo(Ratio.portrait4x5);
        assertThatThrownBy(() -> Ratio.fromValue("2:1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("不支持的画幅比例：2:1");
        assertThatThrownBy(() -> Ratio.fromValue(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void coverSizeGrowsTheShorterEdge() {
        assertThat(Ratios.coverSize(1080, 1080, Ratio.portrait4x5)).containsExactly(1080, 1350);
        assertThat(Ratios.coverSize(2000, 1000, Ratio.square)).containsExactly(2000, 2000);
        assertThat(Ratios.coverSize(1000, 2000, Ratio.landscape16x9)).containsExactly(3555, 2000);
    }

    @Test
    void detectsRatioFromPixels() {
        assertThat(Ratios.ratioOf(1080, 1350)).isEqualTo(Ratio.portrait4x5);
        assertThat(Ratios.ratioOf(2160, 2160)).isEqualTo(Ratio.square);
        assertThat(Ratios.ratioOf(200, 250)).isEqualTo(Ratio.portrait4x5);
        assertThat(Ratios.ratioOf(123, 456)).isNull();
        assertThat(Ratios.matchesRatio(1080, 1350, Ratio.portrait4x5)).isTrue();
        assertThat(Ratios.matchesRatio(1080, 1080, Ratio.portrait4x5)).isFalse();
    }

    @Test
    void fitsEditSizeIntoAllowedRange() {
        assertThat(Ratios.fitEditSize(256, 128)).containsExactly(1024, 512);
        assertThat(Ratios.fitEditSize(1000, 1000)).containsExactly(1000, 1000);
        assertThat(Ratios.fitEditSize(4000, 2000)).containsExactly(2048, 1024);
        assertThat(Ratios.scaledEditSize(600, 400, 2)).containsExactly(1200, 800);
        assertThatThrownBy(() -> Ratios.fitEditSize(0, 100))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("画幅宽高必须为正数");
        assertThatThrownBy(() -> Ratios.scaledEditSize(100, 100, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("放大倍数至少为 1");
    }
}
