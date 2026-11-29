package com.lc.aiphotoediting.common;

/**
 * 速率或配额超限，统一映射为 HTTP 429。
 */
public class TooManyRequestsException extends RuntimeException {

    public TooManyRequestsException(String message) {
        super(message);
    }
}
