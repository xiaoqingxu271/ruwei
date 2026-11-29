-- 乐观锁：同一会话的并发写回只有一个能成功，其余返回 409 而不是静默覆盖
ALTER TABLE edit_sessions
  ADD COLUMN version BIGINT NOT NULL DEFAULT 0 AFTER history_seq;
