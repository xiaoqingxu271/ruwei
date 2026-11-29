package com.lc.aiphotoediting.pixels;

/**
 * 并发的解码/渲染任务过多，等待超时；映射为 503。
 */
public class ImageBusyException extends RuntimeException {

    public ImageBusyException(String message) {
        super(message);
    }
}
