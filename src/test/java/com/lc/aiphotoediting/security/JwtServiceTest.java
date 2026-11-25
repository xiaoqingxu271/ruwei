package com.lc.aiphotoediting.security;

import com.lc.aiphotoediting.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private static final String SECRET = "01234567890123456789012345678901";

    private static JwtService service(long ttlHours) {
        AppProperties properties = new AppProperties(
                "test",
                new AppProperties.Jwt(SECRET, ttlHours),
                new AppProperties.Cookie("session", false));
        return new JwtService(properties);
    }

    @Test
    void issuesAndReadsToken() {
        JwtService service = service(24);
        UUID userId = UUID.randomUUID();

        String token = service.issue(userId);

        assertThat(service.read(token)).contains(userId);
    }

    @Test
    void rejectsTamperedToken() {
        JwtService service = service(24);
        String token = service.issue(UUID.randomUUID());

        assertThat(service.read(token + "x")).isEmpty();
        assertThat(service.read("not-a-token")).isEmpty();
    }

    @Test
    void rejectsExpiredToken() {
        JwtService service = service(-1);

        String token = service.issue(UUID.randomUUID());

        assertThat(service.read(token)).isEmpty();
    }
}
