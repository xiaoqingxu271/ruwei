# 部署（Docker Compose）

第 10 章第 1–5 步：多阶段 Dockerfile、Compose 一键部署、Nginx 反向代理与 HTTPS、Actuator/Micrometer 可观测性、CI 与上线清单。前端构建产物打进 jar 的 `static/`，由 Spring Boot 同源托管；公网入口统一走 Nginx。

## 组成

| 服务 | 镜像 | 宿主机端口 | 说明 |
| --- | --- | --- | --- |
| `nginx` | `nginx:1.27-alpine` | `8080`（HTTP）/ `443`（TLS） | 反向代理、SSE、同源图片 |
| `app` | 本地构建 | `127.0.0.1:7302` | 后端 + 前端静态资源，仅供宿主机调试 |
| `mysql` | `mysql:8.0` | `127.0.0.1:3306` | 数据库，Flyway 自动迁移 |
| `redis` | `redis:5.0` | `127.0.0.1:6379` | Streams 任务队列 + Pub/Sub |
| `minio` | `pgsty/silo`（MinIO 社区延续版，`MINIO_IMAGE_TAG` 固定 release） | `127.0.0.1:7313` / `127.0.0.1:7314` | S3 API / 控制台 |
| `prometheus`（可选） | `prom/prometheus:v2.55.1` | `127.0.0.1:9090` | 指标抓取与告警规则 |
| `grafana`（可选） | `grafana/grafana:11.4.0` | `127.0.0.1:3000` | 预置看板 |

`mysql`、`redis`、`minio` 默认启动；`app` 与 `nginx` 在 `deploy` profile 下，`--profile deploy` 一次拉起全栈。基础设施的宿主端口只绑定 `127.0.0.1`，公网入口只有 Nginx；排障时用 SSH 隧道访问这些端口。

`app` 使用 `prod` profile，连接信息只从环境变量读取；同时 `APP_ENV=production` 会启用启动配置校验，默认 JWT/数据库/MinIO 密码、`COOKIE_SECURE=false`、`localhost` 图片地址都会让应用直接拒绝启动。

## 准备

1. 安装 Docker（含 Compose v2）。
2. 生成配置：

   ```bash
   cp .env.example .env
   openssl rand -base64 48   # 填到 .env 的 JWT_SECRET
   openssl rand -base64 24   # 分别填到 DB_PASSWORD、MYSQL_ROOT_PASSWORD、S3_SECRET_KEY
   ```

   `.env` 已被 gitignore。`JWT_SECRET`、`DB_PASSWORD`、`MYSQL_ROOT_PASSWORD`、`S3_ACCESS_KEY`、`S3_SECRET_KEY` 留空时 `docker compose` 会直接报错，不再使用仓库里的开发默认值。
3. （可选）完整版抠图模型：按 `models/README.md` 下载 `models/u2net.onnx`。整目录会只读挂载到容器 `/app/models`，没有完整版时自动回退随仓库的 `u2netp.onnx`。

## 启动

### 本机 HTTP 调试

仅用于本机验证，不能暴露到公网。在 `.env` 中设置：

```dotenv
APP_ENV=development
COOKIE_SECURE=false
S3_PUBLIC_ENDPOINT=http://localhost:8080
```

```bash
docker compose --profile deploy up -d --build
```

访问 http://localhost:8080 。首次构建会拉取 Node / Maven / Nginx 镜像并下载依赖，耗时较长；之后改业务代码会复用依赖层。

### 生产

必须使用 HTTPS（见下一节），并在 `.env` 保持 `APP_ENV=production`、`COOKIE_SECURE=true`，把 `S3_PUBLIC_ENDPOINT_TLS` 设为证书域名。任何默认密钥、HTTP Cookie 或 `localhost` 图片地址都会让应用在启动阶段失败。

只起基础设施、后端和前端在宿主机开发：

```bash
docker compose up -d mysql redis minio
```

本机已占用 3306/6379/7313 时，在 `.env` 里改 `MYSQL_PORT` / `REDIS_PORT` / `MINIO_PORT`，并保证 `S3_PUBLIC_ENDPOINT` 与 `MINIO_PORT` 一致。

## 反向代理与 HTTPS（第 3 步）

HTTP 配置见 `deploy/nginx/default.conf`：`/` 与 `/api` 转发到 `app:7302`，`/events/` 单独关闭缓冲，`/retouch/` 原样转发 MinIO（保留 Host，导出签名 URL 才能通过校验）。应用只监听回环地址，公网无法绕过 Nginx。

SSE 相关配置不能删：`proxy_buffering off`、`proxy_cache off`、`proxy_read_timeout 660s`（覆盖 10 分钟连接上限）、`X-Accel-Buffering: no`。后端已开启 `server.forward-headers-strategy=framework`，按 `X-Forwarded-*` 还原协议与 Host。

### 启用 HTTPS

1. 准备证书到 `deploy/certs/`（已 gitignore）：
   - `fullchain.pem`
   - `privkey.pem`

   本地自签：

   ```bash
   mkdir -p deploy/certs
   openssl req -x509 -nodes -days 365 -newkey rsa:2048 \
     -keyout deploy/certs/privkey.pem -out deploy/certs/fullchain.pem \
     -subj "/CN=localhost" -addext "subjectAltName=DNS:localhost,IP:127.0.0.1"
   ```

   生产环境用 Let's Encrypt 签发的域名证书，生成后复制/软链到同一目录，或修改 `docker-compose.tls.yml` 的证书挂载路径。

2. `.env` 设置域名，并让 HTTP 直接接 80（可选，便于跳转）：

   ```dotenv
   S3_PUBLIC_ENDPOINT_TLS=https://你的域名
   HTTP_PORT=80
   HTTPS_PORT=443
   ```

   `S3_PUBLIC_ENDPOINT_TLS` 必须与证书域名一致；图片通过 Nginx 的 `/retouch/` 同源返回，避免 HTTPS 页面被 HTTP 图片拦截。桶名不是 `retouch` 时同步修改 `https.conf` 的 location。

3. 叠加启动：

   ```bash
   docker compose -f docker-compose.yml -f docker-compose.tls.yml \
     --profile deploy up -d --build
   ```

   叠加文件会强制 `COOKIE_SECURE=true`、启用 HSTS、HTTP 跳转 HTTPS。访问 `https://你的域名`。

### 证书续期

Nginx 只在启动/重载时读取 `deploy/certs/`，续期后必须重载。推荐用 certbot 的 `--deploy-hook` 调用 `deploy/renew-cert.sh`，它只在真正续期后执行：

```bash
# 手动续期一次（CERT_NAME 为 /etc/letsencrypt/live 下的目录名）
certbot renew --quiet --deploy-hook \
  "CERT_NAME=your-domain.example APP_DIR=/opt/ai-photo-editing sh /opt/ai-photo-editing/deploy/renew-cert.sh"
```

定时任务示例（每天 04:00）：

```cron
0 4 * * * root certbot renew --quiet --deploy-hook "CERT_NAME=your-domain.example APP_DIR=/opt/ai-photo-editing sh /opt/ai-photo-editing/deploy/renew-cert.sh"
```

- 验证钩子：`certbot renew --dry-run` 应能复制证书并重载 Nginx。
- 检查有效期：`openssl x509 -enddate -noout -in deploy/certs/fullchain.pem`。
- 首次申请可用 DNS 验证（推荐，不占用 80 端口），或停掉 Nginx 用 `--standalone`；不要把私钥写进仓库。

## 验证

```bash
curl -i http://localhost:8080/                 # 200，返回前端 index.html
curl -i http://localhost:8080/editor/anything  # 200，SPA 回退到 index.html
curl -i http://localhost:8080/api/health       # database/storage/redis 状态
curl -i http://localhost:8080/api/sessions     # 401，未登录接口仍然受保护
curl -s http://localhost:8080/actuator/health  # {"status":"UP"}，不下发组件详情
curl -s http://127.0.0.1:7302/actuator/prometheus | grep retouch_queue_pending
curl -N http://localhost:8080/events/runs/<id> # 登录后 SSE 应持续输出、15 秒心跳
docker compose --profile deploy ps
docker compose --profile deploy logs -f nginx app
```

浏览器从 Nginx 地址注册、登录、上传、生成走一遍；进度条能实时更新、连接到期后正常关闭；生成的图片地址应指向 `S3_PUBLIC_ENDPOINT`（HTTPS 模式下为证书域名）。

## 可观测性（第 4 步）

| 端点 | 用途 | 公开 |
| --- | --- | --- |
| `/actuator/health` | 聚合健康，只有 `status` | 是（Nginx 放行） |
| `/actuator/health/liveness` | 进程存活 | 是 |
| `/actuator/health/readiness` | 启动完成 + MySQL + Redis | 是，Compose 健康检查使用 |
| `/actuator/prometheus` | Prometheus 抓取格式 | 否（Nginx 404，仅容器网络/回环） |

应用指标（前缀 `retouch_`）：

| 指标 | 说明 |
| --- | --- |
| `retouch_queue_pending_messages` | 消费者组未 ACK 消息数；Redis 不可用时为 NaN |
| `retouch_runs_current{status}` | 当前 `queued` / `running` 任务数 |
| `retouch_runs_enqueued_total` | 投递成功次数 |
| `retouch_runs_enqueue_failed_total` | 投递失败次数 |
| `retouch_runs_started_total{tool}` | 开始执行次数 |
| `retouch_runs_finished_total{tool,outcome}` | 终态次数（succeeded/failed/canceled） |
| `retouch_runs_duration_seconds{tool,outcome}` | 开始到终态耗时 |
| `retouch_runs_recovered_total` | 崩溃恢复重新排队次数 |
| `retouch_runs_lock_busy_total` | 执行锁被其他 worker 占用的次数 |

`storage` 健康指示器会探测 MinIO；测试 profile 通过 `management.health.storage.enabled=false` 关闭。公开健康端点不输出组件详情，详细原因仍看 `/api/health`。

Prometheus 抓取目标用容器网络地址 `app:7302`，或在宿主机抓 `127.0.0.1:7302`（应用端口只绑定回环）。示例：

```yaml
scrape_configs:
  - job_name: ai-photo-editing
    metrics_path: /actuator/prometheus
    static_configs:
      - targets: ["app:7302"]
```

### 监控看板（可选）

```bash
docker compose --profile deploy --profile observability up -d
```

| 服务 | 地址 | 说明 |
| --- | --- | --- |
| Prometheus | http://127.0.0.1:9090 | 抓取 `/actuator/prometheus`，数据保留 15 天 |
| Grafana | http://127.0.0.1:3000 | 默认 `admin / admin`，首次登录后改密码 |
| Alertmanager | 容器内 `alertmanager:9093` | 不发布宿主机端口；只在容器网络内接收 Prometheus 告警 |

- 看板「入微概览」（uid `retouch-overview`）随 provisioning 自动导入：队列积压、当前任务数、完成速率、失败率、工具耗时、锁争用与恢复。
- 告警规则在 `deploy/observability/alerts.yml`：应用不可达、队列积压 > 100 持续 10 分钟、失败率 > 20% 持续 10 分钟、10 分钟锁争用 > 10 次。
- 通知渠道：在 `.env` 设置 `ALERT_WEBHOOK_URL`（钉钉/飞书/Slack 机器人地址），容器启动时渲染进 Alertmanager；未设置时告警仍可在 Prometheus/Grafana 查看，但不会外发。Webhook 地址含密钥，只放 `.env`，不要提交。
- 修改告警或路由后：`docker compose --profile observability up -d alertmanager prometheus`，并用 `docker compose logs alertmanager` 确认配置加载成功。
- 两个端口都只绑定 `127.0.0.1`。远程查看用 SSH 隧道，或在带认证的反向代理后暴露：

  ```bash
  ssh -L 3000:127.0.0.1:3000 -L 9090:127.0.0.1:9090 user@server
  ```

- `GRAFANA_PASSWORD` 在 `.env` 中设置；默认 `admin` 只用于本机，禁止直接对公网开放。

## 关键配置

| 变量 | 作用 |
| --- | --- |
| `JWT_SECRET` | 会话签名密钥，必填；泄露等于所有登录态可伪造 |
| `COOKIE_SECURE` | HTTPS 部署时为 `true`；TLS 叠加文件会强制打开 |
| `S3_ENDPOINT` | 后端读写 MinIO 的容器内地址，固定 `http://minio:9000` |
| `APP_ENV` | `production` 时启用启动配置校验；本机 HTTP 调试才设为 `development` |
| `S3_PUBLIC_ENDPOINT` | HTTP 模式浏览器访问地址，例如 `http://localhost:8080`；签名 URL 包含 Host，必须与实际访问地址一致 |
| `S3_PUBLIC_ENDPOINT_TLS` | HTTPS 模式图片地址，例如 `https://你的域名`，经 `/retouch/` 代理 |
| `HTTP_PORT` / `HTTPS_PORT` | Nginx 宿主机端口，默认 `8080` / `443` |
| `IMAGE_PROVIDER` / `AGNES_API_KEY` | 默认 `mock`；配置 Key 后调用真实模型 |
| `AGNES_BASE_URL` / `AGNES_MODEL` / `AGNES_SIZE` | 生图端点、模型与尺寸，默认 `agnes-image-2.5-flash` / `2K` |
| `AGENT_PROVIDER` / `AGENT_API_KEY` | 对话规划模型，`openai` 表示 OpenAI 兼容端点；未配 Key 时回退规则规划 |
| `AGENT_BASE_URL` / `AGENT_MODEL` / `AGENT_TIMEOUT_SECONDS` | 对话端点、模型与超时，默认百炼 `qwen-plus` / 60 秒 |
| `MATTING_PROVIDER` | `auto`（默认，完整版 → 轻量版 → 本地抠图）或 `corner` |
| `QUEUE_CONSUMER` | 消费者名；默认按 hostname+pid 自动生成，多副本无需手工配置，同一主机多进程可显式覆盖 |
| `LIMITS_ENABLED` | 防滥用限流开关，默认 `true`；只有受信环境才考虑关闭 |
| `LOGIN_LIMIT_PER_5M` / `REGISTER_LIMIT_PER_HOUR` | 按客户端 IP 的登录 / 注册频率上限，默认 `10` / `10` |
| `RUNS_LIMIT_PER_HOUR` / `MAX_ACTIVE_RUNS` | 每用户每小时提交上限（默认 `60`）与同时排队/执行上限（默认 `8`） |
| `BATCH_EXPORT_MAX_BYTES` | 批量结果 ZIP 的原始素材总字节上限，默认 512 MB；超限返回 422 提示分批导出 |
| `BATCH_CONCURRENCY` | 批量图片并发处理数，默认 `3`；调高会缩短总耗时，但同步增加解码/合成的内存峰值 |
| `APP_IMAGE` | 应用镜像；本地构建默认 `ai-photo-editing:local`，CD 时设为 GHCR 的 tag |
| `MINIO_IMAGE_TAG` | S3 服务镜像版本（`pgsty/silo`），默认已固定 release；升级前确认 Silo 发布说明 |
| `BACKUP_RETENTION_DAYS` | `deploy/backup.sh` 保留天数，默认 14 |
| `ALERT_WEBHOOK_URL` | Alertmanager 通知地址；为空时告警不外发 |

不要把这些密钥写进 Dockerfile、compose 默认值或提交到仓库；统一放 `.env`（被 gitignore）或部署平台的环境变量。证书同样不入库。

## 资源与日志

- 各服务默认设置了 `mem_limit`（app 1g、MySQL/MinIO 512m、Redis 256m、Nginx 128m），可用 `*_MEM_LIMIT` 环境变量调整；`app` 的 JVM 会按该上限计算堆大小。
- 容器日志统一 `json-file` 轮转：单文件 10m、保留 3 个（`LOG_MAX_SIZE` / `LOG_MAX_FILE`），避免长期运行写满磁盘。
- `app` 开启优雅停机（`server.shutdown=graceful`，等待 20 秒），compose 的 `stop_grace_period` 为 30 秒；不要在停机等待结束前强制 SIGKILL。

## 数据与备份

- `mysql-data`、`minio-data`、`redis-data` 为命名卷。
- 一键备份：`sh deploy/backup.sh [备份目录]`，生成 `mysql-<UTC 时间>.sql.gz` 与 `minio-<UTC 时间>.tar.gz`；默认目录 `backups/`（已 gitignore），超过 `BACKUP_RETENTION_DAYS`（默认 14 天）的旧备份自动清理。
- 定时任务示例（每天 03:17）：

  ```cron
  17 3 * * * cd /opt/ai-photo-editing && sh deploy/backup.sh >> /var/log/retouch-backup.log 2>&1
  ```

  建议给备份日志配置 logrotate，并定期把 `backups/` 同步到另一台机器或对象存储。
- 恢复前先停 `app`，避免恢复期间继续写入：

  ```bash
  docker compose stop app
  gunzip < backups/mysql-<时间>.sql.gz | \
    docker compose exec -T mysql sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" retouch'
  docker run --rm -v ai-photo-editing_minio-data:/data \
    -v "$PWD/backups":/backup alpine:3.20 \
    sh -c 'cd /data && tar xzf /backup/minio-<时间>.tar.gz'
  docker compose --profile deploy up -d
  ```

- Redis 只承载队列与临时进度，丢失后 `queued/running` 任务由 `RunRecovery` 按规则补偿，不需要备份。
- 每季度至少做一次恢复演练：在临时目录恢复一份备份，确认能启动并打开历史会话。

## CI（第 5 步）

`.github/workflows/ci.yml` 在 push 到 `main` / `master`、PR、打 `v*` tag 时触发：

| Job | 内容 |
| --- | --- |
| `backend` | MySQL 8 + Redis 5 service，MinIO 用 `docker run` 启动到 7313，执行 `sh ./mvnw -B test`，上传 surefire 报告 |
| `frontend` | `npm ci` + `npm run build`（Node 24） |
| `deploy-config` | `docker compose config`（基础与 TLS 叠加）、两个 Nginx 配置的 `nginx -t`（自签临时证书）、`promtool check config/rules`、Grafana 看板 JSON 校验 |
| `image` | 非 PR 时用 Buildx 构建并推送 GHCR（分支名 / `sha-` / `latest` / 语义化版本标签） |
| `release` | push `v*` tag 时创建 GitHub Release，附镜像标签说明 |

- `mvnw` 在仓库中没有可执行位，CI 用 `sh ./mvnw`；本地 Git Bash 仍可直接 `./mvnw`。
- 部署配置 job 依赖服务名可解析：`nginx -t` 用 `--add-host app:127.0.0.1 --add-host minio:127.0.0.1`。
- 上线前逐项核对 `docs/release-checklist.md`（备份、证书、迁移、冒烟、回滚）。

## 镜像发布与 CD

镜像推到 `ghcr.io/<owner>/<repo>`：

| 触发 | 镜像标签 |
| --- | --- |
| push 到 `main` / `master` | 分支名、`sha-<commit>`；默认分支另有 `latest` |
| push `v1.2.3` tag | `1.2.3`、`sha-<commit>`，并创建 GitHub Release |

- 包默认是 private。服务器拉取前用带 `read:packages` 的 PAT 登录，或在包设置里改为 public。
- 服务器按 tag 部署（TLS 再叠加 `docker-compose.tls.yml`）：

  ```bash
  echo "$GHCR_TOKEN" | docker login ghcr.io -u <用户名> --password-stdin
  export APP_IMAGE=ghcr.io/<owner>/<repo>:1.2.3
  docker compose --profile deploy pull app
  docker compose --profile deploy up -d --no-build
  ```

- 回滚把 `APP_IMAGE` 换成上一个 tag，重复 `pull` + `up -d --no-build`；数据库迁移仍按上线清单处理。
- 仓库没有内置自动 SSH 部署任务，避免绑定特定服务器；需要全自动 CD 时，在 CI 增加受保护的 `deploy` job 或接入 ArgoCD/部署平台。

## 已知边界

1. 可选 `observability` profile 已内置 Prometheus、Grafana 看板、基础告警与 Alertmanager 通知；仍没有长期指标存储与多副本高可用，告警外发依赖 `ALERT_WEBHOOK_URL`。
2. 可横向扩容：消费者名按 hostname+pid 自动唯一，执行锁是带 token 的 10 分钟租约并续期，补偿扫描通过 `lock:recovery` 选主，SSE 走 Redis Pub/Sub。注意所有实例共享同一 MySQL/Redis/MinIO，并预留长连接与模型内存。
3. SSE 经过公网负载均衡（云 SLB、Cloudflare 等）时仍需确认其自身不缓冲响应，Nginx 只能保证本层。
