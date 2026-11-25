package com.lc.aiphotoediting.agent;

public class CannotCancelTurnException extends RuntimeException {

    public CannotCancelTurnException() {
        super("当前没有可取消的步骤");
    }
}
