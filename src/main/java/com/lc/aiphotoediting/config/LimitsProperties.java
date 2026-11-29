package com.lc.aiphotoediting.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 防滥用阈值。测试 profile 关闭，业务用例自行构造开启的实例。
 */
@ConfigurationProperties(prefix = "app.limits")
public record LimitsProperties(
        boolean enabled,
        int loginPerFiveMinutes,
        int registerPerHour,
        int runsPerHour,
        int maxActiveRuns
) {

    public LimitsProperties {
        loginPerFiveMinutes = positiveOrDefault(loginPerFiveMinutes, 10);
        registerPerHour = positiveOrDefault(registerPerHour, 10);
        runsPerHour = positiveOrDefault(runsPerHour, 60);
        maxActiveRuns = positiveOrDefault(maxActiveRuns, 8);
    }

    private static int positiveOrDefault(int value, int fallback) {
        return value > 0 ? value : fallback;
    }
}
