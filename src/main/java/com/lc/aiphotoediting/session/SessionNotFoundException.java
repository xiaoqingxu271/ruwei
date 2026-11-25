package com.lc.aiphotoediting.session;

public class SessionNotFoundException extends RuntimeException {

    public SessionNotFoundException() {
        super("会话不存在");
    }
}
