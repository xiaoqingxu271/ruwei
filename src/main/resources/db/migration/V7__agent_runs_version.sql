-- 乐观锁：并发确认/重试同一轮对话时只有一个请求能占用，其余返回 409
ALTER TABLE agent_runs
  ADD COLUMN version BIGINT NOT NULL DEFAULT 0 AFTER error;
