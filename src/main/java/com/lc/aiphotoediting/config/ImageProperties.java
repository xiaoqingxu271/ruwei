package com.lc.aiphotoediting.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.image")
public record ImageProperties(String provider, Mock mock, Agnes agnes) {

    public record Mock(long stepDelayMs) {
    }

    public record Agnes(String baseUrl, String apiKey, String model, String size) {
    }
}
