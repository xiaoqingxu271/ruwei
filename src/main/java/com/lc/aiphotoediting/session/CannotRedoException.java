package com.lc.aiphotoediting.session;

public class CannotRedoException extends RuntimeException {

    public CannotRedoException() {
        super("没有可重做的操作");
    }
}
