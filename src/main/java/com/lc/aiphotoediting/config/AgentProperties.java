package com.lc.aiphotoediting.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.agent")
public record AgentProperties(String provider, OpenAi openai) {

    public record OpenAi(String baseUrl, String apiKey, String model, int timeoutSeconds) {
    }
}
