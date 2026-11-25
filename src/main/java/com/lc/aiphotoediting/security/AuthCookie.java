package com.lc.aiphotoediting.security;

import com.lc.aiphotoediting.config.AppProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class AuthCookie {

    private final AppProperties properties;

    public AuthCookie(AppProperties properties) {
        this.properties = properties;
    }

    public ResponseCookie session(String token) {
        return base(token)
                .maxAge(Duration.ofHours(properties.jwt().ttlHours()))
                .build();
    }

    public ResponseCookie clear() {
        return base("")
                .maxAge(0)
                .build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(properties.cookie().name(), value)
                .httpOnly(true)
                .secure(properties.cookie().secure())
                .sameSite("Lax")
                .path("/");
    }
}
