package com.lc.aiphotoediting.agent;

public class TurnNotFoundException extends RuntimeException {

    public TurnNotFoundException() {
        super("对话不存在");
    }
}
