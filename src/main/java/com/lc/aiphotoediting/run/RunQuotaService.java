package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.common.TooManyRequestsException;
import com.lc.aiphotoediting.config.LimitsProperties;
import com.lc.aiphotoediting.security.RateLimiter;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * 异步任务提交前的用户级配额：同时限制排队/执行中的任务数和每小时提交次数，
 * 防止单个账号刷模型额度或把队列灌满。
 */
@Service
public class RunQuotaService {

    private static final List<RunStatus> ACTIVE = List.of(RunStatus.queued, RunStatus.running);

    private final ToolRunRepository runs;
    private final RateLimiter limiter;
    private final LimitsProperties limits;

    public RunQuotaService(ToolRunRepository runs, RateLimiter limiter, LimitsProperties limits) {
        this.runs = runs;
        this.limiter = limiter;
        this.limits = limits;
    }

    public void check(UUID userId) {
        if (!limits.enabled()) {
            return;
        }
        if (runs.countByUserIdAndStatusIn(userId, ACTIVE) >= limits.maxActiveRuns()) {
            throw new TooManyRequestsException("当前排队或执行中的任务过多，请等前面的任务完成后再试");
        }
        if (!limiter.tryAcquire("quota:runs:" + userId, limits.runsPerHour(), Duration.ofHours(1))) {
            throw new TooManyRequestsException("本小时提交次数已达上限，请稍后再试");
        }
    }
}
