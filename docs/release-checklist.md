# 上线与回滚检查清单

适用于 `docker compose --profile deploy` 的部署方式；命令与配置项见 `docs/deployment.md`。

## 发布前

- [ ] CI 全绿：后端 `./mvnw test`、前端 `npm run build`、`docker compose config`、Nginx `-t`、镜像构建。
- [ ] 备份数据库与对象存储：`sh deploy/backup.sh`，确认 `backups/` 下同时生成 `mysql-*.sql.gz` 与 `minio-*.tar.gz`，并抽查 gzip 可解压。
- [ ] 确认备份定时任务与证书续期定时任务已配置（见 `docs/deployment.md` 的「数据与备份」「证书续期」）。
- [ ] 检查 `.env`：`JWT_SECRET` 已改、数据库/MinIO 密码不是示例值；`APP_ENV=production`、`COOKIE_SECURE=true`、`S3_PUBLIC_ENDPOINT_TLS` 与证书域名一致。
- [ ] 确认基础设施端口没有暴露到公网：`ss -lntp | grep -E ':(3306|6379|7313|7314)\b'` 应只看到 `127.0.0.1`；公网只开 Nginx 的 80/443。
- [ ] 直接访问应用启动后的 `/actuator/health`；如果启动失败，先看日志里的「生产配置不安全」提示，不要用 `APP_ENV=development` 绕过。
- [ ] 检查证书：`openssl x509 -enddate -noout -in deploy/certs/fullchain.pem`，确认不在 7 天内过期。
- [ ] 检查模型：`models/u2net.onnx` 存在（完整版）或确认可回退 `u2netp.onnx`；容器内存足够加载模型。
- [ ] 检查磁盘：`df -h` 与 `docker system df`，镜像/日志/数据库卷有空间。
- [ ] 审阅新增 Flyway 迁移；迁移只向前，回滚要准备对应 SQL。
- [ ] 记录当前镜像版本（commit SHA / tag），用于回滚。

## 部署

- [ ] 拉取目标版本，构建并启动：

  ```bash
  docker compose --profile deploy up -d --build
  # HTTPS：
  docker compose -f docker-compose.yml -f docker-compose.tls.yml --profile deploy up -d --build
  ```

  或使用 CI 发布的镜像（tag 部署，不重新构建）：

  ```bash
  export APP_IMAGE=ghcr.io/<owner>/<repo>:<tag>
  docker compose --profile deploy pull app
  docker compose --profile deploy up -d --no-build
  ```

- [ ] 观察启动日志：`docker compose logs -f app | tail -100`，确认 Flyway 成功、消费者启动、无重复报错。
- [ ] 等待健康：`docker compose --profile deploy ps`，app 为 healthy；`curl -s localhost:8080/actuator/health` 返回 UP。
- [ ] 检查依赖：`/api/health` 的 database/storage/redis 均为 ok；S3 签名地址可打开。

## 发布后冒烟

- [ ] 注册/登录，Cookie 正常（HTTPS 下带 Secure）。
- [ ] 上传图片、开始生成，任务从 queued → running → succeeded。
- [ ] SSE 进度实时更新，15 秒心跳，结束后连接关闭。
- [ ] 画布编辑、撤销/重做、导出下载。
- [ ] 队列指标：`curl -s 127.0.0.1:7302/actuator/prometheus | grep retouch_queue_pending_messages` 无持续增长。
- [ ] 失败率：`retouch_runs_finished_total{outcome="failed"}` 没有异常跳升。
- [ ] 监控（启用 observability profile 时）：Prometheus targets 全部 UP，Grafana 看板有数据，`/alerts` 无意外告警。
- [ ] 通知渠道：`.env` 已设置 `ALERT_WEBHOOK_URL`；`docker compose logs alertmanager` 显示已加载 Webhook 配置，并用一条测试告警确认能收到消息。
- [ ] Nginx 错误日志无 502/504 风暴：`docker compose logs nginx | grep -E " 502 | 504 "`。

## 回滚

1. 切回上一个镜像版本（用记录的 SHA/tag 重新构建或从镜像仓库拉取）。
2. 如果本次包含数据库迁移，先执行备份中的回滚 SQL，再启动旧镜像；不要依赖 `flyway clean`。
3. 重新执行发布后的健康与冒烟检查。
4. 在发布记录中写明回滚原因、时间与数据影响。

## 常见故障速查

| 现象 | 优先检查 |
| --- | --- |
| `/api/health` storage 报错 | MinIO 容器状态、`MINIO_ROOT_*` 与 `S3_*` 是否一致、卷权限 |
| 生成接口 503 | Redis 是否启动、`REDIS_URL`、`retouch:runs` 流与消费者组 |
| 任务卡 queued | RunRecovery 日志、消费者是否存活、队列 pending 指标 |
| 任务卡 running | 执行锁 `lock:run:{id}` 是否仍在续期（键是否存在）、`RunRecovery` 15 分钟补偿是否触发 |
| SSE 不更新 | Nginx `proxy_buffering off`、读超时、云负载均衡是否缓冲 |
| 图片 403 | MinIO 签名 Host 与浏览器访问地址不一致（`S3_PUBLIC_ENDPOINT*`） |
| 登录后立刻 401 | HTTPS 下 `COOKIE_SECURE`、Cookie 域名、反向代理 `X-Forwarded-Proto` |
| 画布保存 409 | 同一会话并发写入；刷新后重试，不要覆盖对方结果 |
