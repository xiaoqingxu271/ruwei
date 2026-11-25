package com.lc.aiphotoediting.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(String env, Jwt jwt, Cookie cookie) {

    public record Jwt(String secret, long ttlHours) {
    }

    public record Cookie(String name, boolean secure) {
    }
}
