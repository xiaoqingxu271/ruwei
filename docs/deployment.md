# 部署（Docker Compose）

第 10 章第 1–2 步：多阶段 Dockerfile + `docker-compose.yml` 一键部署。前端构建产物打进 jar 的 `static/`，由 Spring Boot 同源托管，部署时只需要一个应用容器。

## 组成

| 服务 | 镜像 | 宿主机端口 | 说明 |
| --- | --- | --- | --- |
| `app` | 本地构建 | `7302` | 后端 + 前端静态资源 |
| `mysql` | `mysql:8.0` | `3306` | 数据库，Flyway 自动迁移 |
| `redis` | `redis:5.0` | `6379` | Streams 任务队列 + Pub/Sub |
| `minio` | `minio/minio` | `7313` / `7314` | S3 API / 控制台 |

`mysql`、`redis`、`minio` 默认启动；`app` 在 `deploy` profile 下，`--profile deploy` 一次拉起全栈。

## 准备

1. 安装 Docker（含 Compose v2）。
2. 生成配置：

   ```bash
   cp .env.example .env
   openssl rand -base64 48   # 把输出填到 .env 的 JWT_SECRET
   ```

   `.env` 已被 gitignore；生产环境同时修改 `DB_PASSWORD`、`S3_SECRET_KEY`、`MYSQL_ROOT_PASSWORD`。
3. （可选）完整版抠图模型：按 `models/README.md` 下载 `models/u2net.onnx`。整目录会只读挂载到容器 `/app/models`，没有完整版时自动回退随仓库的 `u2netp.onnx`。

## 启动

```bash
docker compose --profile deploy up -d --build
```

首次构建会拉取 Node / Maven / JRE 镜像并下载依赖，耗时较长；之后改业务代码会复用依赖层。

只起基础设施、后端和前端在宿主机开发：

```bash
docker compose up -d mysql redis minio
```

本机已占用 3306/6379/7313 时，在 `.env` 里改 `MYSQL_PORT` / `REDIS_PORT` / `MINIO_PORT`，并保证 `S3_PUBLIC_ENDPOINT` 与 `MINIO_PORT` 一致。

## 验证

```bash
curl -i http://localhost:7302/                 # 200，返回前端 index.html
curl -i http://localhost:7302/editor/anything  # 200，SPA 回退到 index.html
curl -i http://localhost:7302/api/health       # database/storage/redis 状态
curl -i http://localhost:7302/api/sessions     # 401，未登录接口仍然受保护
docker compose --profile deploy ps
docker compose --profile deploy logs -f app
```

浏览器打开 `http://localhost:7302` 注册、登录、上传、生成走一遍；生成的图片地址应指向 `S3_PUBLIC_ENDPOINT`。

## 关键配置

| 变量 | 作用 |
| --- | --- |
| `JWT_SECRET` | 会话签名密钥，必填；泄露等于所有登录态可伪造 |
| `COOKIE_SECURE` | HTTPS 部署时改为 `true`，Cookie 只走加密连接 |
| `S3_ENDPOINT` | 后端读写 MinIO 的容器内地址，固定 `http://minio:9000` |
| `S3_PUBLIC_ENDPOINT` | 浏览器访问 MinIO 的地址；签名 URL 包含 Host，必须与浏览器实际访问地址一致 |
| `IMAGE_PROVIDER` / `AGNES_API_KEY` | 默认 `mock`；配置 Key 后调用真实模型 |
| `MATTING_PROVIDER` | `auto`（默认，完整版 → 轻量版 → 本地抠图）或 `corner` |

不要把这些密钥写进 Dockerfile、compose 默认值或提交到仓库；统一放 `.env`（被 gitignore）或部署平台的环境变量。

## 数据与备份

- `mysql-data`、`minio-data`、`redis-data` 为命名卷。
- 备份数据库：`docker compose exec mysql mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" retouch > retouch.sql`
- 备份对象存储：直接备份 `minio-data` 卷，或在 MinIO 控制台配置镜像/版本化。
- Redis 只承载队列与临时进度，丢失后 `queued/running` 任务由 `RunRecovery` 按规则补偿，不需要备份。

## 已知边界（下一步）

1. 应用直接暴露 7302，没有反向代理；HTTPS、域名、SSE 的 `proxy_buffering off` 需要在第 3 步加 Nginx。
2. 没有健康探针/指标暴露（Actuator 未引入），第 4 步补。
3. `app` 单实例。队列消费者按 `queue.consumer` 固定为 `worker`，横向扩容前需要让消费者名按实例唯一，第 5 步处理。
4. 镜像构建仍在构建阶段跑前端 `tsc`，未接入 CI；第 5 步把 `./mvnw test` + `docker build` 放进流水线。
