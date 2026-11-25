package com.lc.aiphotoediting.storage;

import java.io.InputStream;

/**
 * 对象存储抽象。业务代码只依赖这个接口，换 MinIO / OSS / R2 时只替换实现。
 */
public interface StorageService {

    void ensureBucket();

    void put(String key, InputStream data, long size, String contentType);

    InputStream get(String key);

    void delete(String key);

    String signedUrl(String key);
}
