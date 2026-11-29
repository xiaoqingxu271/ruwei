package com.lc.aiphotoediting.session;

/**
 * 同一会话的并发写入冲突：乐观锁或编辑历史序号唯一键被打败。
 * 调用方应提示用户刷新后重试，而不是覆盖另一端的修改。
 */
public class SessionConflictException extends RuntimeException {

    public SessionConflictException(Throwable cause) {
        super("画布已被其他操作修改，请刷新后重试", cause);
    }
}
