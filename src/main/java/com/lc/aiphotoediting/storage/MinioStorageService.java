package com.lc.aiphotoediting.storage;

import com.lc.aiphotoediting.config.StorageProperties;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.concurrent.TimeUnit;

@Service
public class MinioStorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(MinioStorageService.class);

    private final MinioClient client;
    private final MinioClient publicClient;
    private final StorageProperties properties;

    public MinioStorageService(StorageProperties properties) {
        this.properties = properties;
        this.client = builder(properties.endpoint(), properties).build();
        this.publicClient = builder(properties.resolvedPublicEndpoint(), properties).build();
    }

    @PostConstruct
    void initialize() {
        try {
            ensureBucket();
        } catch (StorageException exception) {
            // 不阻塞应用启动；/api/health 和上传接口会暴露具体错误
            log.warn("MinIO 桶初始化失败：{}", exception.getMessage());
        }
    }

    @Override
    public void ensureBucket() {
        try {
            boolean exists = client.bucketExists(
                    BucketExistsArgs.builder().bucket(properties.bucket()).build());
            if (!exists) {
                client.makeBucket(MakeBucketArgs.builder().bucket(properties.bucket()).build());
                log.info("已创建 MinIO 桶：{}", properties.bucket());
            }
        } catch (Exception exception) {
            throw new StorageException("MinIO 桶不可用：" + properties.bucket(), exception);
        }
    }

    @Override
    public void put(String key, InputStream data, long size, String contentType) {
        try {
            client.putObject(PutObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(key)
                    .stream(data, size, -1)
                    .contentType(contentType)
                    .build());
        } catch (Exception exception) {
            throw new StorageException("写入对象失败：" + key, exception);
        }
    }

    @Override
    public InputStream get(String key) {
        try {
            return client.getObject(GetObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(key)
                    .build());
        } catch (Exception exception) {
            throw new StorageException("读取对象失败：" + key, exception);
        }
    }

    @Override
    public void delete(String key) {
        try {
            client.removeObject(RemoveObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(key)
                    .build());
        } catch (Exception exception) {
            throw new StorageException("删除对象失败：" + key, exception);
        }
    }

    @Override
    public String signedUrl(String key) {
        int ttl = properties.urlTtlSeconds() > 0 ? properties.urlTtlSeconds() : 900;
        try {
            return publicClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(properties.bucket())
                    .object(key)
                    .expiry(ttl, TimeUnit.SECONDS)
                    .build());
        } catch (Exception exception) {
            throw new StorageException("生成签名 URL 失败：" + key, exception);
        }
    }

    private static MinioClient.Builder builder(String endpoint, StorageProperties properties) {
        return MinioClient.builder()
                .endpoint(endpoint)
                .credentials(properties.accessKey(), properties.secretKey());
    }
}
