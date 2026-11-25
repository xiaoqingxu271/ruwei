package com.lc.aiphotoediting.asset;

public record ImageMeta(
        String imageFormat,
        String contentType,
        String extension,
        int width,
        int height,
        int sizeBytes,
        boolean hasAlpha
) {
}
