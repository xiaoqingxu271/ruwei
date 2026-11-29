package com.lc.aiphotoediting.config;

import jakarta.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 生产环境配置闸门：缺省开发密钥、HTTP Cookie、本机图片地址等问题
 * 在启动阶段直接失败，避免带着可被利用的默认值上线。
 */
@Component
public class ProductionConfigValidator {

    private static final String PRODUCTION = "production";

    private static final Set<String> KNOWN_DEV_VALUES = Set.of(
            "dev-only-secret-please-change-in-production",
            "retouch_dev",
            "retouch_root_dev",
            "minioadmin",
            "changeme",
            "change-me");

    private final AppProperties app;
    private final StorageProperties storage;
    private final Environment environment;

    public ProductionConfigValidator(AppProperties app, StorageProperties storage,
                                     Environment environment) {
        this.app = app;
        this.storage = storage;
        this.environment = environment;
    }

    @PostConstruct
    void validate() {
        if (app.env() == null || !PRODUCTION.equals(app.env().strip().toLowerCase(Locale.ROOT))) {
            return;
        }

        List<String> problems = new ArrayList<>();
        checkJwt(problems);
        checkCookie(problems);
        checkStorage(problems);
        checkDatabase(problems);

        if (!problems.isEmpty()) {
            throw new IllegalStateException("生产配置不安全，拒绝启动：\n- "
                    + String.join("\n- ", problems));
        }
    }

    private void checkJwt(List<String> problems) {
        String secret = app.jwt() == null ? null : app.jwt().secret();
        if (isMissingOrDev(secret)) {
            problems.add("JWT_SECRET 必须替换为随机密钥（openssl rand -base64 48），不能使用仓库默认值");
        } else if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            problems.add("JWT_SECRET 至少需要 32 字节");
        }
    }

    private void checkCookie(List<String> problems) {
        if (app.cookie() == null || !app.cookie().secure()) {
            problems.add("COOKIE_SECURE 必须为 true；生产环境请启用 HTTPS");
        }
    }

    private void checkStorage(List<String> problems) {
        if (isMissingOrDev(storage.secretKey())) {
            problems.add("S3_SECRET_KEY 必须替换为强密码，不能使用仓库默认值");
        }
        if (isMissing(storage.accessKey())) {
            problems.add("S3_ACCESS_KEY 不能为空");
        }
        if (isMissing(storage.publicEndpoint())) {
            problems.add("S3_PUBLIC_ENDPOINT 必须设置为浏览器可访问的对外地址");
            return;
        }

        URI uri = parse(storage.publicEndpoint());
        if (uri == null || uri.getHost() == null || uri.getScheme() == null) {
            problems.add("S3_PUBLIC_ENDPOINT 必须是完整的 http(s) 地址");
            return;
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            problems.add("S3_PUBLIC_ENDPOINT 必须是完整的 http(s) 地址");
        }
        if (isLocalHost(uri.getHost())) {
            problems.add("S3_PUBLIC_ENDPOINT 不能使用 localhost/127.0.0.1，否则远程用户加载不到图片");
        }
    }

    private void checkDatabase(List<String> problems) {
        String password = environment.getProperty("spring.datasource.password");
        if (isMissingOrDev(password)) {
            problems.add("DB_PASSWORD 必须替换为强密码，不能使用仓库默认值");
        }
    }

    private static URI parse(String value) {
        try {
            return new URI(value.strip());
        } catch (URISyntaxException exception) {
            return null;
        }
    }

    private static boolean isLocalHost(String host) {
        String normalized = host.strip().toLowerCase(Locale.ROOT);
        return normalized.equals("localhost")
                || normalized.equals("127.0.0.1")
                || normalized.equals("0.0.0.0")
                || normalized.equals("::1")
                || normalized.equals("[::1]")
                || normalized.endsWith(".localhost");
    }

    private static boolean isMissingOrDev(String value) {
        if (isMissing(value)) {
            return true;
        }
        return KNOWN_DEV_VALUES.contains(value.strip().toLowerCase(Locale.ROOT));
    }

    private static boolean isMissing(String value) {
        return value == null || value.isBlank();
    }
}
