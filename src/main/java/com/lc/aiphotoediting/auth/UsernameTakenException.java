package com.lc.aiphotoediting.auth;

public class UsernameTakenException extends RuntimeException {

    public UsernameTakenException() {
        super("该用户名已被占用");
    }
}
