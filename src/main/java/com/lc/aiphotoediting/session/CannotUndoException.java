package com.lc.aiphotoediting.session;

public class CannotUndoException extends RuntimeException {

    public CannotUndoException() {
        super("没有可撤销的操作");
    }
}
