package com.lc.aiphotoediting.agent;

public class CannotRetryTurnException extends RuntimeException {

    public CannotRetryTurnException() {
        super("没有失败的步骤可重试");
    }
}
