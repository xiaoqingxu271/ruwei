package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.common.TooManyRequestsException;
import com.lc.aiphotoediting.config.LimitsProperties;
import com.lc.aiphotoediting.security.RateLimiter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.Collection;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RunQuotaServiceTest {

    private static final UUID USER = UUID.randomUUID();

    @Mock
    private ToolRunRepository runs;

    @Mock
    private RateLimiter limiter;

    @Test
    void rejectsWhenTooManyRunsAreAlreadyActive() {
        RunQuotaService quota = quota(true, 60, 2);
        when(runs.countByUserIdAndStatusIn(eq(USER), any(Collection.class))).thenReturn(2L);

        assertThatThrownBy(() -> quota.check(USER))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("排队");
    }

    @Test
    void rejectsWhenTheHourlyBudgetIsExhausted() {
        RunQuotaService quota = quota(true, 60, 8);
        when(runs.countByUserIdAndStatusIn(eq(USER), any(Collection.class))).thenReturn(0L);
        when(limiter.tryAcquire(anyString(), eq(60), eq(Duration.ofHours(1)))).thenReturn(false);

        assertThatThrownBy(() -> quota.check(USER))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("次数");
    }

    @Test
    void allowsAUserWithinBothLimits() {
        RunQuotaService quota = quota(true, 60, 8);
        when(runs.countByUserIdAndStatusIn(eq(USER), any(Collection.class))).thenReturn(0L);
        when(limiter.tryAcquire(anyString(), eq(60), eq(Duration.ofHours(1)))).thenReturn(true);

        assertThatCode(() -> quota.check(USER)).doesNotThrowAnyException();
    }

    @Test
    void doesNothingWhenLimitsAreDisabled() {
        RunQuotaService quota = quota(false, 60, 8);

        assertThatCode(() -> quota.check(USER)).doesNotThrowAnyException();

        verifyNoInteractions(runs, limiter);
    }

    private RunQuotaService quota(boolean enabled, int runsPerHour, int maxActiveRuns) {
        return new RunQuotaService(runs, limiter,
                new LimitsProperties(enabled, 10, 10, runsPerHour, maxActiveRuns));
    }
}
