package com.lc.aiphotoediting.agent;

public class CannotConfirmTurnException extends RuntimeException {

    public CannotConfirmTurnException() {
        super("当前没有待确认的步骤");
    }
}
