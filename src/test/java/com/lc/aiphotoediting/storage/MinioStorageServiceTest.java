package com.lc.aiphotoediting.storage;

import com.lc.aiphotoediting.config.StorageProperties;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MinioStorageServiceTest {

    private static final StorageProperties PROPERTIES = new StorageProperties(
            "http://127.0.0.1:7313",
            "http://127.0.0.1:7313",
            "retouch",
            "retouch_dev",
            "retouch",
            900);

    @Test
    void writesReadsSignsAndDeletesObject() throws Exception {
        MinioStorageService storage = new MinioStorageService(PROPERTIES);
        boolean available = true;
        try {
            storage.ensureBucket();
        } catch (RuntimeException exception) {
            available = false;
        }
        Assumptions.assumeTrue(available, "MinIO 不可用，跳过对象存储测试");

        String key = "tests/" + UUID.randomUUID() + ".txt";
        byte[] content = "hello minio".getBytes(StandardCharsets.UTF_8);

        storage.put(key, new ByteArrayInputStream(content), content.length, "text/plain");
        try (InputStream stream = storage.get(key)) {
            assertThat(stream.readAllBytes()).isEqualTo(content);
        }
        assertThat(storage.signedUrl(key)).contains("X-Amz-Signature");

        storage.delete(key);
    }
}
