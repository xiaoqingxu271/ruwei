package com.lc.aiphotoediting.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionConfigValidatorTest {

    private static final String SAFE_JWT = "production-secret-production-secret";

    @Test
    void allowsDevelopmentWithRepositoryDefaults() {
        ProductionConfigValidator validator = validator(
                "development", "dev-only-secret-please-change-in-production", false,
                "http://localhost:7313", "retouch_dev", "retouch_dev");

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void rejectsTheDevelopmentJwtSecretInProduction() {
        ProductionConfigValidator validator = validator(
                "production", "dev-only-secret-please-change-in-production", true,
                "https://photos.example.com", "strong-s3-secret", "strong-db-password");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void rejectsJwtSecretsShorterThanThirtyTwoBytes() {
        ProductionConfigValidator validator = validator(
                "production", "too-short", true,
                "https://photos.example.com", "strong-s3-secret", "strong-db-password");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void rejectsAnInsecureCookieInProduction() {
        ProductionConfigValidator validator = validator(
                "production", SAFE_JWT, false,
                "https://photos.example.com", "strong-s3-secret", "strong-db-password");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("COOKIE_SECURE");
    }

    @Test
    void rejectsALocalhostPublicEndpointInProduction() {
        ProductionConfigValidator validator = validator(
                "production", SAFE_JWT, true,
                "http://localhost:7313", "strong-s3-secret", "strong-db-password");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("S3_PUBLIC_ENDPOINT");
    }

    @Test
    void rejectsAMissingPublicEndpointInProduction() {
        ProductionConfigValidator validator = validator(
                "production", SAFE_JWT, true,
                "", "strong-s3-secret", "strong-db-password");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("S3_PUBLIC_ENDPOINT");
    }

    @Test
    void rejectsTheDefaultStorageSecretInProduction() {
        ProductionConfigValidator validator = validator(
                "production", SAFE_JWT, true,
                "https://photos.example.com", "retouch_dev", "strong-db-password");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("S3_SECRET_KEY");
    }

    @Test
    void rejectsTheDefaultDatabasePasswordInProduction() {
        ProductionConfigValidator validator = validator(
                "production", SAFE_JWT, true,
                "https://photos.example.com", "strong-s3-secret", "retouch_dev");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD");
    }

    @Test
    void acceptsACompleteProductionConfiguration() {
        ProductionConfigValidator validator = validator(
                "production", SAFE_JWT, true,
                "https://photos.example.com", "strong-s3-secret", "strong-db-password");

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    private static ProductionConfigValidator validator(String env, String jwtSecret,
                                                       boolean secureCookie,
                                                       String publicEndpoint,
                                                       String storageSecret,
                                                       String databasePassword) {
        AppProperties app = new AppProperties(
                env,
                new AppProperties.Jwt(jwtSecret, 24),
                new AppProperties.Cookie("session", secureCookie));
        StorageProperties storage = new StorageProperties(
                "http://minio:9000", publicEndpoint, "retouch", storageSecret, "retouch", 900);
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("spring.datasource.password", databasePassword);
        return new ProductionConfigValidator(app, storage, environment);
    }
}
