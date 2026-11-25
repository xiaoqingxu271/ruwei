package com.lc.aiphotoediting.provider;

import java.util.List;

/**
 * 图片模型适配层。新增平台只需实现本接口并在 {@link ProviderConfig} 登记。
 */
public interface ImageProvider {

    String name();

    /**
     * @return count 张图片的 PNG 字节
     * @throws ProviderException 模型服务不可用或返回失败
     */
    List<byte[]> generate(GenerateRequest request, ProgressCallback onProgress);

    /**
     * 按提示词改已有图片；{@code width}/{@code height} 有值时同时改画幅。
     */
    List<byte[]> edit(EditRequest request, ProgressCallback onProgress);

    /**
     * 提高分辨率，不改变构图。
     */
    byte[] upscale(byte[] image, int scale, ProgressCallback onProgress);
}
