package com.lc.aiphotoediting.provider;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ImageOpsUpscaleTest {

    @Test
    void allowsTargetsWithinTheMemoryBudget() {
        assertThat(ImageOps.upscaleFits(3000, 3000, 2)).isTrue();
        assertThat(ImageOps.upscaleFits(1080, 1920, 4)).isTrue();
    }

    @Test
    void rejectsTargetsThatWouldNeedTooMuchMemory() {
        assertThat(ImageOps.upscaleFits(4000, 4000, 4)).isFalse();
        assertThat(ImageOps.upscaleFits(5000, 5000, 2)).isFalse();
    }
}
