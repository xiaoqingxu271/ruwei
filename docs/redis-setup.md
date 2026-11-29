# 本机 Redis 启动与排查

第 3 章起，生成任务走 Redis Streams，进度走 Redis Pub/Sub。开发机使用 Windows 版 Redis 5.0.14.1，无需 Docker。

## 启动

```bash
cd "D:/Software/Redis-x64-5.0.14.1"
./redis-server.exe redis.windows.conf
```

默认监听 `127.0.0.1:6379`，没有密码。保持该终端不关闭。

## 验证

```bash
"D:/Software/Redis-x64-5.0.14.1/redis-cli.exe" ping
# PONG
```

也可以查看应用健康检查：

```bash
curl -s http://127.0.0.1:7302/api/health
# {"api":"ok","database":"ok","storage":"ok","redis":"ok"}
```

## 关键键

| 用途 | 键 | 说明 |
| --- | --- | --- |
| 任务流 | `retouch:runs` | 字段 `run_id`，消费者组 `workers` |
| 执行锁 | `lock:run:{run_id}` | 带 token 的 `SET NX EX 600`；执行中续期，按 token 条件释放 |
| 补偿选主 | `lock:recovery` | 带 token 的 `SET NX EX 90`；每轮续期，只有 leader 扫描 |
| 进度频道 | `run:{run_id}` | Pub/Sub，SSE 订阅后转发 |

测试环境使用独立的流 `retouch-test:runs`，避免与开发进程互相抢消息。

## 常用排查命令

```bash
CLI="D:/Software/Redis-x64-5.0.14.1/redis-cli.exe"

$CLI XLEN retouch:runs
$CLI XINFO GROUPS retouch:runs
$CLI XPENDING retouch:runs workers
$CLI XRANGE retouch:runs - + COUNT 5
```

- `XLEN`：流里累计消息数
- `XINFO GROUPS`：`pending`、`last-delivered-id`、消费者列表
- `XPENDING`：未被 ACK 的消息；worker 崩溃后 60 秒会被自动认领

## 清空开发数据

```bash
$CLI DEL retouch:runs
```

删除后重启后端会重新创建流与消费者组（`XGROUP CREATE ... MKSTREAM`）。

## 版本说明

本机是 Redis 5.0，没有 `XAUTOCLAIM`（6.2+）。应用使用 `XPENDING` + `XCLAIM` 做崩溃恢复，功能等价。升级到 6.2+ 后可以改为 `XAUTOCLAIM`。
