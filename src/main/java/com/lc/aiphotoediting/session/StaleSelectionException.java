package com.lc.aiphotoediting.session;

public class StaleSelectionException extends RuntimeException {

    public StaleSelectionException() {
        this("画布已更新，请重新选择");
    }

    public StaleSelectionException(String message) {
        super(message);
    }
}
