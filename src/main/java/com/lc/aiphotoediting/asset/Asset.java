package com.lc.aiphotoediting.asset;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "assets")
public class Asset {

    @Id
    @Column(columnDefinition = "char(36)")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "char(36)")
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AssetKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AssetSource source;

    @Column(name = "storage_key", nullable = false, length = 255, unique = true)
    private String storageKey;

    @Column(name = "image_format", nullable = false, length = 8)
    private String imageFormat;

    @Column(nullable = false)
    private int width;

    @Column(nullable = false)
    private int height;

    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    @Column(name = "has_alpha", nullable = false)
    private boolean hasAlpha;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Asset() {
    }

    public Asset(
            UUID id,
            UUID userId,
            AssetKind kind,
            AssetSource source,
            String storageKey,
            String imageFormat,
            int width,
            int height,
            int sizeBytes,
            boolean hasAlpha
    ) {
        this.id = id;
        this.userId = userId;
        this.kind = kind;
        this.source = source;
        this.storageKey = storageKey;
        this.imageFormat = imageFormat;
        this.width = width;
        this.height = height;
        this.sizeBytes = sizeBytes;
        this.hasAlpha = hasAlpha;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public AssetKind getKind() {
        return kind;
    }

    public AssetSource getSource() {
        return source;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getImageFormat() {
        return imageFormat;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getSizeBytes() {
        return sizeBytes;
    }

    public boolean isHasAlpha() {
        return hasAlpha;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
