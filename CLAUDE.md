# CLAUDE.md

## 项目

入微（RUWEI）的 Java 版，Spring Boot 4.1.3 + Java 21 + MySQL 8.0。
按 `docs/java-springboot-tutorial.md` 的章节顺序实现，原 Python 参考项目位于 `D:\Code\ai-picture-editor`。
待办与当前阶段范围见 `docs/todo-init-and-auth.md`。

## 工程规范

### 提交粒度

- **完成一个可独立验证的模块就提交**（如素材上传、图片 Provider、队列与推送、画布），不要攒到章节结束才一次提交。
- **一次提交只包含一个模块的改动**；不要跨模块提交（例如把画布改动混进生成接口的提交）。跨模块的公共重构单独成一次提交，并在信息里说明原因。
- 提交前必须跑通 `./mvnw test`；提交信息写清该模块的完成范围与关键决策。
- 文档（`README.md`、`docs/`）跟随对应模块一起提交，不单独堆积到最后。

### 依赖按需引入

- **只在实际开发某个模块、真正用到某个库时，才往 `pom.xml` 添加该依赖**；不为后续章节预埋依赖。
- 引入依赖时在当次提交或任务说明中写清用途，例如「JJWT：签发/校验会话令牌」。
- 优先使用 Spring Boot BOM 管理的版本；仅 BOM 未管理的库才显式写 `<version>`。
- 暂时用不到的依赖（如 Actuator、OpenCV）等对应章节开始时再加。

**第 3 章已按需引入**：MinIO SDK、TwelveMonkeys WebP、`spring-boot-starter-data-redis`（Streams 任务队列 + Pub/Sub 进度推送）。
**第 6 章已按需引入**：ONNX Runtime（U2Net 抠图推理，固定 1.20.0）。
**第 10 章已按需引入**：Actuator + Micrometer Prometheus registry（健康检查与指标抓取）。

### Spring Boot 4 注意

- Flyway 自动配置由 `spring-boot-starter-flyway` 引入；只加 `flyway-core` 不会自动执行迁移。
- 测试注解 `@AutoConfigureMockMvc` 位于 `org.springframework.boot.webmvc.test.autoconfigure`。
- 默认使用 Jackson 3，包名为 `tools.jackson.*`，不要照抄 Jackson 2 的 `com.fasterxml.jackson.*` 示例。

### 对象存储

- 本地开发使用 MinIO，S3 兼容；启动方式见 `docs/minio-setup.md`。
- 业务代码只依赖 `com.lc.aiphotoediting.storage.StorageService`，换 OSS/R2 时只替换实现类。
- MinIO 未启动时应用仍可启动，`/api/health` 的 `storage` 会显示 `error`。

### 图片模型

- 业务代码只依赖 `provider/ImageProvider`；`ProviderConfig` 按 `app.image.provider` 选 `mock` / `agnes`，未配置 Key 时回退 Mock。
- Agnes（OpenAI 风格，`agnes-image-2.5-flash`）的真实 Key 只放被 git 忽略的 `local.properties` 或环境变量 `AGNES_API_KEY`，不得写入源码、文档或提交。
- 模型只接受固定比例；4:5 请求最近的 3:4，返回后由 `ImageOps.normalize` 等比覆盖并居中裁切成交付尺寸。
- 测试 profile 强制 `provider: mock`，测试不得请求外部模型。

### 抠图（U2Net / ONNX）

- 业务代码只依赖 `pixels/MattingService`；`remove_background` 与 `split_layers` 共用。
- `app.matting.provider`：`auto`（默认，按 model-path → fallback-model-path → 本地边缘连通依次尝试）或 `corner`（强制本地抠图）。模型缺失、加载或推理失败都必须降级，不能让工具失败。
- 完整版 `models/u2net.onnx`（176 MB）已 gitignore，按 `models/README.md` 下载，`auto` 检测到就优先使用；轻量版 `models/u2netp.onnx`（4.4 MB，Apache-2.0）随仓库提供作兜底。两个路径分别由 `U2NET_MODEL` / `U2NET_FALLBACK_MODEL` 覆盖。
- ONNX Runtime 固定 **1.20.0**：1.31.x 在 Windows + JDK 21 上创建环境即崩溃。升级前先跑 `U2NetMatteTest` 的真实推理用例。
- 测试 profile 强制 `app.matting.provider: corner`，测试不得依赖模型文件；真实推理用例用 `Assumptions` 在模型缺失时跳过。

### 画布与会话

- `LayerDocument / Layer / Transform` 是画布的唯一事实来源，JSON 字段名必须与前端契约一致（snake_case）；反序列化缺省值在 record 紧凑构造器里兜底。
- `edit_sessions.document` 以 `Map<String,Object>` + `ObjectMapper` 整份读写，避免 Hibernate 自带 mapper 绕开全局命名策略。
- 图片墙显式写 `position`，当前图固定在最前；不要依赖插入顺序。
- `revision` 在任何画布/当前图变化时递增；历史表 `edit_history` 用 `seq` 唯一，撤销/重做按 `before/result` 快照恢复。
- 异步任务的会话写回与 `succeeded` 必须通过 `ToolRunService.complete` 在同一事务、持有任务行锁完成：`queued/running` 取消后迟到的结果不得再写画布；状态流转统一用加锁读，不要退回无锁 `findById`。
- `edit_sessions.version` 是 JPA 乐观锁；所有会话写入必须走 `SessionService.flush`（`saveAndFlush`），冲突翻译为 `SessionConflictException` → 409。不要退回普通 `save`，否则并发写会覆盖对方画布。
- `agent_runs.version` 同理：确认/重试必须先 `saveAndFlush` 占用这一轮再执行步骤，并发后到者由乐观锁拒绝（409），不能先跑工具再落状态，否则会重复提交任务。

### 队列与进度推送

- 本地 Redis 5.0，启动与排查见 `docs/redis-setup.md`；Redis 未启动时应用仍可启动，但生成任务会返回 503。
- 任务走 Redis Streams：流 `retouch:runs`、消费者组 `workers`，消息体只有 `run_id`；`XADD` 必须带 `MAXLEN ~`（`app.queue.max-length`，默认 10000），否则流会无界增长。
- 补偿扫描补投前先写 `recovery:requeue:{id}`（TTL 10 分钟）去重，投递失败立即释放；不要让轮询每 60 秒对同一 `queued` 任务重复 `XADD`。
- 消费者名未配置时按 hostname + pid 自动生成（容器/机器之间唯一）；同一主机多进程或需要固定名称时用 `QUEUE_CONSUMER` 覆盖。
- 消费前先查 `tool_runs.status`，终态直接跳过；再用 `lock:run:{id}` 的带 token 租约防止并发重复执行：TTL 10 分钟、执行中每 2 分钟用 Lua 比对 token 续期，释放同样按 token 条件删除。不要退回固定值 `SET NX EX` + 无条件 `DEL`，否则长任务会被重复执行或误删他人的锁。
- **ACK 只在确定已处理时发送**：`ToolRunExecutor.Outcome` 为 `BUSY`（锁被占用）或遇到临时异常时保留消息，交给 `XCLAIM` 重试，不能因锁占用把消息 ACK 掉。
- `RunRecovery` 启动时与每 60 秒补偿一次：`queued` 超过 30 秒重新投递；`running` 超过 15 分钟且锁不存在时 `recover` 回 `queued`；同一任务最多恢复 3 次，超过标记失败。
- 同一轮补偿里由 `AgentRecovery` 回填 Agent 计划：引用终态任务的步骤交给 `continuePlan`；每轮每轮对话只推进一个步骤，不要绕过它直接改计划状态。
- 补偿扫描用 Redis 租约 `lock:recovery` 选主（TTL 90 秒、每轮续期），多实例只有一个实例扫描；退出时按 token 释放，故障时等 TTL 过期自动接管。
- 未 ACK 消息用 `XPENDING` + `XCLAIM` 认领（Redis 5 没有 `XAUTOCLAIM`）。
- 进度走 Pub/Sub 频道 `run:{id}`；SSE 路径固定为 `/events/runs/{id}`（不挂在 `/api` 下），15 秒心跳、10 分钟上限、终态关闭。
- `spring.data.redis.timeout` 必须大于 `XREADGROUP` 的 BLOCK 时间，否则阻塞读会先被客户端判超时。

### 防滥用（限流与配额）

- 固定窗口计数统一走 `security/RateLimiter`（`INCR` + 首次 `PEXPIRE` 同一段 Lua），Redis 故障时放行并告警，不要改成失败即拒绝。
- 登录/注册按客户端 IP 限流（`X-Real-IP` → `X-Forwarded-For` 首项 → `remoteAddr`）；异步任务按用户限流，必须同时限制「排队+执行中数量」与「每小时提交次数」。
- 阈值集中在 `app.limits`（`LimitsProperties`），生产通过 `LIMITS_ENABLED` / `LOGIN_LIMIT_PER_5M` / `REGISTER_LIMIT_PER_HOUR` / `RUNS_LIMIT_PER_HOUR` / `MAX_ACTIVE_RUNS` 调整；测试 profile 必须关闭，避免用例互相触发 429。
- 超限只抛 `TooManyRequestsException`，由 `GlobalExceptionHandler` 统一映射 429；不要在 Controller 里手写响应。

### 部署（Docker）

- Dockerfile 三阶段：Node 构建前端 → Maven 把 `frontend/dist` 拷进 `src/main/resources/static` 后打包 → JRE 运行。前端只构建一次，不要再起独立的 Nginx 静态容器。
- 新增前端路由必须同步 `web/SpaController` 与 `SecurityConfig` 的 GET 放行列表，否则刷新页面会 404/401；页面放行、接口仍全部要求登录。
- Compose 里 `S3_ENDPOINT` 是后端访问 MinIO 的容器内地址，`S3_PUBLIC_ENDPOINT` 是浏览器访问地址；签名 URL 的 Host 必须与浏览器一致，两者不能混用。
- MySQL / Redis / MinIO 的宿主端口只绑 `127.0.0.1`，公网只开 Nginx；不要把 `3306`、`6379`、`7313`、`7314` 直接发布出去。
- `app` 运行 `prod` profile，连接信息只从环境变量注入；`APP_ENV=production` 时 `ProductionConfigValidator` 会拒绝默认密钥、HTTP Cookie 和 localhost 图片地址，不要用 `development` 绕过生产校验。
- 密钥只从被 gitignore 的 `.env` 注入，不写进 Dockerfile、compose 默认值或文档；`JWT_SECRET` 缺失时 compose 直接报错。
- compose 所有服务共享 `x-logging` 轮转与 `mem_limit`；`app` 的 `stop_grace_period`（30s）必须大于 `spring.lifecycle.timeout-per-shutdown-phase`（20s），否则优雅停机会被 SIGKILL 截断。
- `models/` 整目录只读挂载，不 COPY 完整模型进镜像（176 MB 且已 gitignore）；没有完整版时应用自动回退 `u2netp.onnx`。
- 公网入口只走 Nginx，`app` 端口只绑定 `127.0.0.1`。改 Nginx 时不要删 SSE 的 `proxy_buffering off`、`proxy_read_timeout 660s` 与 `X-Accel-Buffering: no`。
- 生产 profile 关闭 springdoc（`/api/docs`、`/api/openapi.json` 返回 404）；不要让 Swagger 在公网可达。
- 安全响应头统一在 `SecurityConfig` 设置（CSP、`X-Frame-Options: DENY`、nosniff、Referrer-Policy）；新增外部资源域名时同步调整 `img-src`/`connect-src`，不要整体放开 `script-src`。
- HTTPS 用 `docker-compose.tls.yml` 叠加，强制 `COOKIE_SECURE=true` 并启用 HSTS；证书放 gitignore 的 `deploy/certs/`。
- HTTPS 下图片必须与页面同源：走 Nginx `/retouch/` 代理 MinIO，`S3_PUBLIC_ENDPOINT_TLS` 用证书域名；转发 MinIO 时必须保留原始 Host，否则签名校验失败。

### 内存上限

- 导出打包在内存完成：读取素材必须边读边计数（`app.export.max-bytes`，默认 64 MB），画布导出前先按 4000 万像素拒绝；不要用 `readAllBytes` 或省略上限。
- 放大后的像素上限由 `ImageOps.upscaleFits` 统一判断（6000 万），两个 Provider 都要走它；不要各自写死更大的阈值。
- 解码与画布合成统一走 `ImageWorkGuard`（4 个并发配额，等待 30 秒后返回 503）；新增会解码大图或整张合成的入口必须包一层，不要直接调用 `ImageIO`/`new BufferedImage` 放大图。
- 批量处理默认 3 张并发（`app.batch.concurrency`，`BATCH_CONCURRENCY` 覆盖），处理器内用固定线程池；调高前先确认容器内存与 `ImageWorkGuard` 配额，1 GB 容器不建议超过 4。

### 可观测性

- Actuator 只暴露 `health,prometheus`；公开健康端点 `show-details: never`，Nginx 只放行 `/actuator/health`，其余 `/actuator/*` 返回 404。
- Prometheus 只允许容器网络或回环访问，不要加到 Nginx 公网入口；`app` 端口保持只绑 `127.0.0.1`。
- 任务指标统一走 `RunMetrics`（前缀 `retouch.runs.*` / `retouch.queue.pending_messages`）。新增状态流转要在 `ToolRunService` 补打点，不要在各工具里散落计数。
- 新增 Gauge 查询外部依赖时必须在回调里捕获异常并返回 `NaN`，避免一次抓取失败导致整个 `/actuator/prometheus` 500。
- readiness 只包含 `readinessState,db,redis`；MinIO 故障不应阻塞应用启动，存储状态看整体 health 与 `/api/health`。
- `/api/health` 匿名可访问，结果缓存 30 秒；不要在 Controller 里每次请求都直接探测下游。
- 监控栈是可选 `observability` profile：Prometheus/Grafana 端口只绑 `127.0.0.1`，`GRAFANA_PASSWORD` 默认值仅限本机；不要直接对公网开放。
- Alertmanager 不发布宿主机端口，`ALERT_WEBHOOK_URL` 只从 `.env` 注入；模板中的占位 URL 必须保持合法，否则 CI 的 `amtool check-config` 会失败。
- 备份与证书续期脚本在 `deploy/`（`backup.sh`、`renew-cert.sh`），新增脚本必须同步 CI 的 `sh -n` 检查；备份目录 `backups/` 已 gitignore。
- MinIO 官方镜像 2026-09 已下架，改用社区延续版 `pgsty/silo`（drop-in：环境变量、`server /data`、S3 API 与磁盘格式不变）。`MINIO_IMAGE_TAG` 固定 release，不要改回 `latest`；升级时先确认 Silo 发布说明并在发布记录里写明。
- 新增指标时同步 `deploy/observability/alerts.yml` 与 Grafana 看板（`deploy/observability/grafana/dashboards/retouch.json`）；CI 会跑 `promtool check config/rules` 和看板 JSON 校验。

### CI

- `.github/workflows/ci.yml`：后端测试起 MySQL/Redis service，并用 `docker run` 起 MinIO（映射 7313，匹配默认 `S3_ENDPOINT`）；前端 `npm ci && npm run build`；部署 job 跑 `docker compose config`、两个 Nginx 配置的 `nginx -t`、`promtool` 与看板 JSON 校验；镜像 job 在非 PR 时推送 GHCR（分支/sha/latest/版本标签），`v*` tag 另建 Release。
- CD 通过 `APP_IMAGE` 指定 GHCR 标签后 `pull app` + `up -d --no-build`；不要给 app 服务写死镜像地址，也不要自动部署到未配置的服务器。
- `mvnw` 没有可执行位，CI 里用 `sh ./mvnw`，不要改成 `./mvnw`。
- 新增部署相关文件必须同步进 `deploy-config` job，否则等于没校验；新增环境变量要同步 `.env.example` 和文档。
- 发布流程以 `docs/release-checklist.md` 为准；Flyway 只向前，回滚必须准备 SQL 与备份，不使用 `flyway clean`。

### 数据库约定（MySQL 8.0）

- UUID 主键存 `char(36)`，并设置 `hibernate.type.preferred_uuid_jdbc_type=CHAR`；不要用默认的 `binary(16)`。
- 时间统一存 UTC：JDBC URL 带 `connectionTimeZone=UTC`，并设置 `hibernate.jdbc.time_zone=UTC`。
- `username` 使用 `utf8mb4_bin`，保持大小写敏感。
- JSON 列只做整份读写，不使用 PG 专有的 JSON 路径语法。
