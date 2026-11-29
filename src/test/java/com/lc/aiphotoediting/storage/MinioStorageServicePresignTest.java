package com.lc.aiphotoediting.storage;

import com.lc.aiphotoediting.config.StorageProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 签名必须在本地完成，不能回连公共地址：生产上公共地址是 nginx 的 8080 入口，
 * SDK 为了定位 bucket 会请求 {@code /retouch?location=}，nginx 会 301 到丢失端口的地址，
 * 导致整个素材列表 500。
 */
class MinioStorageServicePresignTest {

    @Test
    void signsUrlWithoutContactingEndpoint() {
        // 指向必然连不上的地址：签名一旦发起网络请求就会抛 StorageException
        StorageProperties properties = new StorageProperties(
                "http://127.0.0.1:1",
                "http://127.0.0.1:1",
                "retouch",
                "retouch_dev",
                "retouch",
                900);

        String url = new MinioStorageService(properties).signedUrl("tests/a.png");

        assertThat(url)
                .startsWith("http://127.0.0.1:1/retouch/tests/a.png?")
                .contains("X-Amz-Signature");
    }
}
