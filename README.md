# 入微（RUWEI）

会听指令、按图层修图的 AI 修图工作台。

> 产品名：入微（RUWEI）；仓库/项目名：`ruwei`。Java 包名 `com.lc.aiphotoediting`、Maven artifactId `ai-photo-editing` 与 Compose 项目名保持不变，避免影响既有镜像、部署路径和数据卷。品牌规范见 `docs/brand.md`。

Spring Boot 4.1.3 + Java 21 + MySQL 8.0。按 `docs/java-springboot-tutorial.md` 的章节顺序实现。

当前完成：教程第 1–9 章——项目初始化与认证、素材与生成队列、画布与会话、工具外壳与 Agent、像素与 AI 工具、选区与局部编辑、图层拆分与图层操作、多步计划与人机协作；第 10 章第 1–5 步——多阶段 Dockerfile、Compose 一键部署、Nginx/HTTPS/SSE 代理、Actuator/Micrometer 可观测性与 CI/上线清单。

## 环境

- JDK 21
- Maven（用仓库自带的 `mvnw` 即可）
- Node 20+（本机 Node 26）
- MySQL 8.0
- MinIO（第 3 章起，本机 `D:\Software\minio`，见 `docs/minio-setup.md`）
- Redis 5.0+（第 3 章起，本机 `D:\Software\Redis-x64-5.0.14.1`，见 `docs/redis-setup.md`）

## 首次启动

### 1. 初始化数据库

需要 MySQL root 权限，只需执行一次：

```bash
"D:/Software/MySQL/MySQL Server 8.0/bin/mysql.exe" -u root -p < docs/sql/init.sql
```

脚本会创建 `retouch`、`retouch_test` 两个库和 `retouch / retouch_dev` 账号，不删除任何已有数据。

### 2. 启动 MinIO（第 3 章起）

```bash
cd "D:/Software/minio"
MINIO_ROOT_USER=retouch MINIO_ROOT_PASSWORD=retouch_dev \
  ./minio.exe server "D:/Software/minio/data" \
  --address ":7313" --console-address ":7314"
```

- S3 API：http://127.0.0.1:7313
- 控制台：http://127.0.0.1:7314（`retouch / retouch_dev`）
- 桶 `retouch` 由后端启动时自动创建

详细说明见 `docs/minio-setup.md`。

### 3. 启动 Redis（第 3 章起）

```bash
cd "D:/Software/Redis-x64-5.0.14.1"
./redis-server.exe redis.windows.conf
```

默认 `redis://127.0.0.1:6379`，无密码。详细说明见 `docs/redis-setup.md`。

### 4. 启动后端

```bash
./mvnw spring-boot:run
```

- API：http://localhost:7302
- Swagger：http://localhost:7302/api/docs（仅开发环境；生产 profile 已关闭）
- 健康检查：http://localhost:7302/api/health（包含 database / storage / redis；结果缓存 30 秒，避免匿名探针放大下游压力）

首次启动时 Flyway 会自动执行 `src/main/resources/db/migration/` 下的迁移。后端启动时会同时启动 Redis Streams 消费者。

### 5. 启动前端

```bash
cd frontend
npm ci
npm run dev
```

访问 http://127.0.0.1:7301 ，Vite 会把 `/api` 和 `/events` 代理到后端 7302。

## 容器化部署

```bash
cp .env.example .env
# 填 JWT_SECRET，并把 DB_PASSWORD / MYSQL_ROOT_PASSWORD / S3_SECRET_KEY 换成强密码
# 本机 HTTP 调试再加：APP_ENV=development、COOKIE_SECURE=false、S3_PUBLIC_ENDPOINT=http://localhost:8080
docker compose --profile deploy up -d --build
```

启动后访问 http://localhost:8080 （Nginx 入口；应用 7302、MySQL/Redis/MinIO 的宿主端口都只绑定回环地址）。前端在镜像构建时打进 jar 的 `static/`，由后端同源托管页面与 SPA 路由；`models/` 整目录只读挂载，完整版 U2Net 存在时优先使用。

生产环境必须保持 `APP_ENV=production`、启用 HTTPS 并设置 `S3_PUBLIC_ENDPOINT_TLS`；应用启动时会拒绝默认密钥、HTTP Cookie 和 `localhost` 图片地址。

HTTPS：把证书放到 `deploy/certs/`，然后叠加 `docker-compose.tls.yml` 启动；Nginx 已配置 SSE 关闭缓冲、10 分钟读超时和 MinIO 同源代理。证书生成、域名与回滚说明见 `docs/deployment.md`。

监控：`/actuator/health` 给编排探活（只有状态），`/actuator/prometheus` 提供队列积压、任务数量与耗时等指标，仅容器网络/回环可访问；Nginx 只放行健康检查。可选 `--profile observability` 会启动 Prometheus + Grafana + Alertmanager（看板与告警自动导入，端口仅绑定回环；设置 `ALERT_WEBHOOK_URL` 后告警可推送到钉钉/飞书/Slack），说明见 `docs/deployment.md`。备份用 `sh deploy/backup.sh`，证书续期用 `deploy/renew-cert.sh`。

CI：`.github/workflows/ci.yml` 跑后端测试（MySQL/Redis/MinIO）、前端构建、Compose/Nginx/Prometheus 配置校验；主分支与 tag 会构建并推送 GHCR 镜像，`v*` tag 同时创建 Release。服务器通过 `APP_IMAGE` 拉取指定 tag 部署；上线前按 `docs/release-checklist.md` 核对备份、证书、迁移与回滚。

### 界面与设计系统

- 中性石墨深色界面配青柠识别色：`#0f110f` 画布、`#171916` 面板、`#cff275` 主按钮与焦点，颜色主要由商品作品承担，不使用蓝紫渐变或霓虹光晕。
- `frontend/public/showcase/` 包含六组商品场景与三组精修前原图，均为已标注的 AI 演示素材；网页统一加载 1200×900 WebP。
- 首页采用全屏沉浸式作品首屏、居中创作入口、非等宽案例画廊和可键盘操作的前后对比滑杆；创作页支持文字生成、上传精修和模板填入。
- 左侧 76px 图标加文字导航常驻；编辑器主工具为点选、笔刷、裁剪、去背景、换背景、调色，翻转、扩图、超分、拆层归入“更多”菜单。
- 配色、圆角、阴影、字号统一使用 `frontend/src/index.css` 的 `@theme` token，图标统一使用 `lucide-react`；保留跳过导航、焦点环、减少动效和键盘快捷键。
- 页面：落地页、登录/注册、创作、编辑器（对话 + 画布 + 图层面板 + 图片墙）、候选选择、导出物料、批量编辑与批量进度。
- 小屏适配：编辑器面板宽度分三档，工具区可横向滚动；首页在移动端保留作品与对比功能，不隐藏核心视觉内容。

## 用户认证接口

| 方法 | 路径 | 说明 | 成功状态 |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | 注册并写入会话 Cookie | 201 |
| POST | `/api/auth/login` | 登录并写入会话 Cookie | 200 |
| POST | `/api/auth/logout` | 清除会话 Cookie | 204 |
| GET | `/api/auth/me` | 当前用户 | 200 / 401 |

- 请求体：`{"username":"...","password":"..."}`
- 响应体：`{"id":"...","username":"..."}`
- 错误体：`{"detail":"中文提示"}`
- 会话：JWT 放在 HttpOnly Cookie `session` 中，`SameSite=Lax`，开发环境不启用 `Secure`

## 限流与配额

- 固定窗口计数存在 Redis（`INCR` + 首次 `PEXPIRE` 在同一段 Lua 里），Redis 故障时放行并告警，不因计数设施故障拖垮登录或已提交任务
- 注册按客户端 IP 每小时 `REGISTER_LIMIT_PER_HOUR` 次（默认 10）；登录按 IP 每 5 分钟 `LOGIN_LIMIT_PER_5M` 次（默认 10）
- 异步生成/编辑按用户限制：排队 + 执行中任务数不超过 `MAX_ACTIVE_RUNS`（默认 8），每小时提交不超过 `RUNS_LIMIT_PER_HOUR`（默认 60）
- 超限统一返回 `429` 与 `{"detail":"中文提示"}`；`LIMITS_ENABLED=false` 可整体关闭（仅建议测试或受信环境）
- 客户端地址优先取 Nginx 写入的 `X-Real-IP`，其次 `X-Forwarded-For` 首项，最后回退 `remoteAddr`

## 素材接口

以下接口都需要登录（携带 `session` Cookie）。

| 方法 | 路径 | 说明 | 成功状态 |
| --- | --- | --- | --- |
| POST | `/api/assets` | 上传图片，`multipart/form-data` 字段名 `file` | 201 |
| GET | `/api/assets?limit=50` | 当前用户的素材，按创建时间倒序 | 200 |
| GET | `/api/assets/{id}` | 素材详情 | 200 / 404 |
| GET | `/api/assets/library` | 素材库分组（当前无会话表，统一归入「未归入会话」） | 200 |

- 支持格式：JPG、PNG、WebP；单文件 ≤ 20 MB；短边 ≥ 32 px；总像素 ≤ 5000 万
- 上传后由服务端用 ImageIO 实际解码校验，不信任扩展名
- 响应字段：`id`、`kind`、`source`、`image_format`、`width`、`height`、`size_bytes`、`has_alpha`、`created_at`、`url`
- `url` 是指向 MinIO 的预签名地址，默认 15 分钟有效
- 文件对象键为 `users/{user_id}/{asset_id}.{ext}`；数据库写入失败时会回滚删除已上传的对象
- 错误：非图片 422、超过 20 MB 413、素材不存在 404、对象存储不可用 503

## 图片生成 Provider

- 接口：`provider/ImageProvider`，方法 `generate` / `edit` / `upscale`，均带进度回调
- 选择方式：`app.image.provider`（环境变量 `IMAGE_PROVIDER`），支持 `mock` 与 `agnes`
- `MockImageProvider`（默认）：按提示词 SHA-256 生成稳定的占位图，无需 API Key，也不产生调用费用；每张图默认等待 400 ms 模拟耗时，可用 `IMAGE_MOCK_DELAY_MS` 调整
- `AgnesImageProvider`：OpenAI 风格图像接口（`agnes-image-2.5-flash`），文生图和图生图都走 `/images/generations`
  - 需要 `AGNES_API_KEY`；base-url、model、画质档位分别用 `AGNES_BASE_URL`、`AGNES_MODEL`、`AGNES_SIZE`（`1K`/`2K`/`3K`/`4K`）覆盖
  - Key 只放在被 git 忽略的 `local.properties` 或环境变量里，不要写进源码、文档或提交
  - 模型只接受固定比例（1:1、3:4、4:3、16:9、9:16、2:3、3:2、21:9），4:5 会按最接近的 3:4 请求，返回后再裁切成交付尺寸
  - 多张候选图按最多 3 路并发请求；单次调用读取超时 300 秒
- 输出统一为 PNG 字节；`edit` 传入 `width/height` 时同时改画幅（扩图）；`upscale` 为本地双三次放大，不调用模型

本地启用 Agnes：

```properties
# local.properties（已被 .gitignore 忽略，由 application.yaml 自动导入）
app.image.provider=agnes
app.image.agnes.api-key=你的 Key
```

## 抠图模型（U2Net / ONNX）

- 入口：`pixels/MattingService`，`remove_background` 与 `split_layers` 共用同一套抠图
- 选择方式：`app.matting.provider`（`MATTING_PROVIDER`），默认 `auto`，按顺序尝试完整版模型 → 轻量版模型 → 本地边缘连通抠图；`corner` 可强制走最后一步
- 模型：
  - `models/u2net.onnx`：完整版（176 MB，精度更高），体积超 Git 托管限制，**不入库**，按 `models/README.md` 自行下载；`auto` 检测到就优先使用
  - `models/u2netp.onnx`：轻量版（4.4 MB，Apache-2.0），随仓库提供，作为全新克隆的默认兜底
  - 路径分别由 `app.matting.model-path`（`U2NET_MODEL`）与 `app.matting.fallback-model-path`（`U2NET_FALLBACK_MODEL`）配置
- 推理：ONNX Runtime **1.20.0**（已锁定）。实测 1.31.x 在 Windows + JDK 21 上创建环境即崩溃，升级前先跑 `U2NetMatteTest` 的真实推理用例
- 显著性图与原图 alpha 相乘，保留原有透明区域；模型缺失、加载失败或推理异常时自动尝试下一个候选，最终回退本地抠图，工具不会因此失败
- 测试 profile 强制 `provider: corner`；`U2NetMatteTest` 在本机有完整版时用完整版、否则用轻量版跑一次真实推理，模型都不存在则跳过
- 模型来源、许可证与哈希见 `models/README.md`

## 画幅比例

- `ratio/Ratio`：`1:1`、`4:5`、`3:4`、`9:16`、`16:9`，固定交付尺寸 1080 短边（16:9 为 1920×1080）
- `ratio/Ratios`：`sizeOf`、`coverSize`（扩图刚好包住原图）、`matchesRatio`、`ratioOf`、`fitEditSize`（编辑接口边长限制 512–2048）

## 任务状态机

`run/ToolRun` 对应 `tool_runs` 表，记录 `params/result`（JSON）、进度、阶段与错误。

- 状态：`queued → running → succeeded / failed / canceled`，终态不可再流转
- `queued` 可直接取消；`running` 可成功、失败或取消
- 进度只增不减，成功后固定 100；开始后 `started_at`，结束时 `finished_at`
- 重复投递由后续队列层按 `status` 与 Redis 锁做幂等
- 状态流转统一走加锁读；异步结果写回与成功标记在同一事务内完成，执行期间被取消的任务不会把结果写进画布，写回失败也不会留下「成功但没有画布」的状态

## 生成与任务接口

| 方法 | 路径 | 说明 | 成功状态 |
| --- | --- | --- | --- |
| POST | `/api/generations` | 提交文生图任务，异步入队 | 202 |
| POST | `/api/edits` | 提交图生图任务，异步入队 | 202 |
| POST | `/api/upscales` | 提交放大任务，异步入队 | 202 |
| GET | `/api/runs/{id}` | 任务快照与候选图（含重新签发的 URL） | 200 / 404 |
| GET | `/events/runs/{id}` | SSE 进度推送，终态自动关闭 | 200 |

- 文生图请求体：`prompt`（必填，≤1500 字）、`ratio`、`count`（1–6）、`negative_prompt`、`seed`、`reference_asset_ids`（最多 3 张，必须是自己的素材）
- 图生图请求体：`image_asset_id`（必填，自己的素材）、`prompt`（必填）、`ratio`（可选；不传则保持原图比例，边长缩放到 512–2048）、`count`（1–6，默认 1）、`negative_prompt`
- 放大请求体：`asset_id`（必填）、`scale`（2–4，默认 2）；当前为本地双三次插值，不调用模型
- 编辑与放大都返回同样的 `RunOut`，并通过 `/api/runs/{id}` 或 SSE 查看进度与结果；产物 `kind=generated`、`source=tool`
- 响应字段：`id`、`tool`、`status`、`progress`、`stage`、`error`、`prompt`、`candidates`、`result`
- 任务投递到 Redis Stream `retouch:runs`，消费者组 `workers`；`XADD` 带 `MAXLEN ~`（默认 10000，`QUEUE_MAX_LENGTH` 可调），长期运行流不会无界增长
- 消费前检查终态，并用 `lock:run:{id}` 的带 token 租约防止并发重复执行（执行中续期、按 token 条件释放）
- 消息只在确定已处理（执行完成、已终态、任务不存在）后 ACK；锁被其他 worker 持有或临时故障时保留消息，等待重新认领
- 未 ACK 的旧消息在 60 秒后通过 `XPENDING` + `XCLAIM` 认领（兼容 Redis 5，无 `XAUTOCLAIM`）
- 断点恢复：启动时与每 60 秒扫描一次——`queued` 超过 30 秒重新投递；`running` 超过 15 分钟且执行锁已消失时放回 `queued` 再投递；同一任务最多恢复 3 次，超过直接标记失败并给出中文原因；多实例通过 `lock:recovery` 租约选主，只有一个实例扫描
- 补投去重：每次补投前写 `recovery:requeue:{id}`（10 分钟），worker 积压时不会每轮重复 `XADD`；投递失败立即释放标记，下一轮照常重试
- 进度事件发到 Redis 频道 `run:{id}`，SSE 每 15 秒发送一次心跳注释，单个连接最长 10 分钟
- Mock 模式下不需要任何外部 Key：提交提示词后四宫格会依次出现候选图

## 会话与画布

| 方法 | 路径 | 说明 | 成功状态 |
| --- | --- | --- | --- |
| POST | `/api/sessions` | 新建会话，可同时带入图片墙 | 201 |
| GET | `/api/sessions` | 当前用户的会话列表（按更新时间倒序） | 200 |
| GET | `/api/sessions/{id}` | 会话详情：文档、图片墙、上一版文档、撤销/重做可用性 | 200 / 404 |
| PATCH | `/api/sessions/{id}` | 改标题；带 `current_asset_id` 时切换当前图 | 200 / 404 / 409 |
| DELETE | `/api/sessions/{id}` | 删除会话（历史/图片墙/Agent 记录级联清理，素材保留） | 204 / 404 |
| GET | `/api/sessions/{id}/history` | 最近 20 条编辑记录（倒序） | 200 / 404 |
| POST | `/api/sessions/{id}/tools` | 工具调用：文档工具同步生效，像素/生成工具入队 | 202 / 404 / 409 / 422 |
| POST | `/api/sessions/{id}/selection` | 点选或笔刷生成选区 | 200 / 409 / 422 |
| GET | `/api/sessions/{id}/selection` | 当前修订号的选区 | 200 / 204 |
| POST | `/api/sessions/{id}/selection/prepare` | 预热选区（当前无操作，为 SAM 预留） | 204 |
| DELETE | `/api/sessions/{id}/selection` | 清除选区 | 204 |
| POST | `/api/sessions/{id}/undo` | 撤销到上一步的 `before` 快照 | 200 / 404 / 409 |
| POST | `/api/sessions/{id}/redo` | 重做到下一步的 `result` 快照 | 200 / 404 / 409 |
| POST | `/api/sessions/{id}/exports` | 导出 zip：当前画布合成图或指定素材 + `manifest.json` | 200 / 404 / 422 |
| GET | `/api/sessions/{id}/messages` | Agent 对话记录（按创建时间升序） | 200 / 404 |
| POST | `/api/sessions/{id}/messages` | 发送一句指令，返回本轮计划 | 201 / 404 |
| POST | `/api/sessions/{id}/messages/stream` | 流式发送：`phase/thinking/step/turn/error` SSE 事件 | 200 / 404 |
| POST | `/api/sessions/{id}/messages/{tid}/confirm` | 确认并执行多步计划 | 200 / 404 / 409 |
| POST | `/api/sessions/{id}/messages/{tid}/cancel` | 取消待执行步骤 | 200 / 404 / 409 |
| POST | `/api/sessions/{id}/messages/{tid}/retry` | 重试失败步骤 | 200 / 404 / 409 |

- 创建请求：`current_asset_id`（必填，自己的素材）、`asset_ids`（可选，图片墙顺序）、`title`（默认「未命名会话」）
- 文档结构：`{width, height, layers}`；图层字段 `id/kind/name/width/height/asset_id/transform/opacity/visible/locked/source_hash/text/font_size/fill`
- 新建会话时由素材生成一张锁定的底图图层；图片墙按显式 `position` 排序，当前图固定在最前
- 切换当前图会恢复该图上次的画布；如果画布被裁剪过或从未出现过，则按素材原生尺寸重建
- 每次可撤销编辑写一条 `edit_history`（`params.before` / `result`），只保留最近 20 条；`revision` 随编辑递增，撤销/重做恢复快照里的 revision
- 撤销/重做不可用时返回 409「没有可撤销/重做的操作」；新编辑会删除 `seq > history_seq` 的重做分支
- 工具请求 `{tool, params}` 先按 `ToolSpec` 的 schema 校验（缺参、类型、枚举、范围均为中文 422），再按 `queued` 同步执行或入队；`layer_id` 缺省时作用于最上层可见图像层，值为 `null` 视同未传
- 异步工具完成后由执行外壳写回会话：新文档 / 采用图 / 图片墙 / `edit_history` / `revision` 一次提交；只有素材进图片墙时也会留下编辑记录
- 会话写入使用 `edit_sessions.version` 乐观锁：同一会话的并发修改（含异步工具写回）只有一个能成功，其余返回 409「画布已被其他操作修改，请刷新后重试」；异步任务以同样的原因失败，不覆盖对方的画布与历史
- `GET /api/tools` 返回 `name/label/description/schema/queued/session_required/needs_approval`，前端工具栏与 Agent 共用
- `adjust_image` 用 Java 像素循环实现 11 项调色（亮度、对比度、高光、阴影、色温、色调、饱和度、自然饱和度、锐化、清晰度、晕影），保留 alpha；`remove_background` 优先用 U2Net ONNX 输出 alpha 遮罩，模型不可用时降级为边缘连通生长（局部颜色容差 + 边缘样本色域双重约束，移除面积异常时退回四角键色兜底），结果标记为 `subject`
- `replace_background` / `expand_canvas` 用当前画布拍平后调用 `ImageProvider`；`upscale_image` 在会话内拍平后本地插值。单图自动采用，已拆层或一次多张只进图片墙
- `needs_approval` 目前只是元数据：`replace_background`、`expand_canvas` 标记为需要审批，拦截逻辑留到第 9 章
- 选区存 Redis `selection:{sessionId}`（24 小时 TTL），只存 `revision`、`mask_asset_id` 与点选标记；画布 revision 变化后旧选区不再返回
- 请求体 `{revision, points?, strokes?, radius?, append?}`，坐标均为 0–1 归一化值；点选与笔刷二选一，`append` 与当前选区取并集
- 点选暂用颜色容差泛洪（魔法棒），区域过小时用圆圈兜底；笔刷按短边比例取宽，3 点以上闭合成面
- 遮罩以 `kind=mask` 素材保存，返回签名 URL；参数错误 422，修订号过期 409「画布已更新，请重新选择」
- `erase_region` / `replace_region` 需要选区：模型改整层后只把遮罩内结果合成回图层，选区外保持原字节；消除先把遮罩外扩 3 px，两者都羽化 1 px
- 局部工具未点名 `layer_id` 时取选区覆盖的最上层可见图像；遮罩与该层无交集返回「选区没有覆盖到该图层」；成功后清除选区
- `split_layers` 把画布拆成锁定的「背景」层与可移动的「主体」层：主体用 U2Net 抠图提取（不可用时降级为边缘连通抠图），背景先挖空主体再按最近背景色传播补洞、模型修补；文字层原样保留。背景层 id 固定，已拆过会直接返回当前文档，不递增 `revision`
- `promote_object_to_layer` 把当前选区提升为独立图层：按选区外接框抠图成层，原位置补背景；未拆层写回「背景 + 物体」，已拆层则合成背景、其他图像层在选区处打孔，物体层压在文字层下方
- 提升以遮罩哈希（`source_hash` 前 16 位）做幂等键，重复提升同一选区直接返回当前文档、清除选区；没有选区返回「请先点选或涂抹要拆出的物体」
- `include_text` 参数保留但暂不生成文字层：OCR 留到后续章节，接入后只需在拆层流程里补一步文字识别
- 选区遮罩与 `revision` 对规划模型隐藏，由界面在发送时携带；导出与拍平共用 `CanvasRenderer`，`includeText=false` 时不把文字烘进主体
- 导出请求 `{asset_ids}` 为空时用 Java2D 合成当前画布（PNG）；否则按顺序打包会话内素材。文件名走 `Content-Disposition`，zip 内含 `manifest.json`（标题、会话、条目尺寸与比例）
- 会话内指定素材导出时，越权或不在图片墙中的素材返回 422「素材不在该会话中」
- 导出在内存里打包有上限：素材原始字节合计 64 MB（`EXPORT_MAX_BYTES`）、画布不超过 4000 万像素，超限返回 422「导出内容过大，请分批导出」，避免大素材把进程打爆
- 放大后的像素上限 6000 万（约 240 MB ARGB），超出返回可读原因；12MP 原图可放大 2 倍，4 倍仅适用于小图
- 解码与画布合成共享 4 个并发配额（`ImageWorkGuard`）；排队超过 30 秒返回 503「图片处理繁忙，请稍后重试」

## Agent 对话

- 规划器通过 `app.agent.provider` 选择：默认 `mock`（关键词规则，无需 Key）；`openai` 走 OpenAI 兼容的 `/chat/completions`（默认 DashScope 兼容模式），未配置 Key 时自动回退 Mock
- 工具签名来自 `ToolRegistry`：服务端校验与模型函数调用共用同一份 JSON Schema，`scale_layer` 的界面专用 `x/y` 对模型隐藏
- 单步计划立即执行；多步计划先落为 `queued`，用户确认后按顺序执行，每步创建 `tool_runs` 并写 `edit_history`
- 计划落库前整体校验：步数 ≤ 8、步骤 id 唯一、工具已注册、参数按 schema、依赖存在且无环；有问题整轮 `failed`，不执行任何步骤
- `needs_approval` 工具（`replace_background`、`expand_canvas`）在计划里进入 `waiting`，单步也要确认；确认后 `waiting → pending` 并标记 `approved`，步骤返回 `needs_approval` 供界面显示「需确认」
- 确认/重试先以乐观锁原子占用这一轮（`agent_runs.version`）再提交步骤；并发点击只有一个请求会执行，其余返回 409
- 取消计划时先把已提交的 `queued/running` 任务置为 `canceled`，再取消剩余步骤
- 异步步骤提交后本轮停在 `running`，任务终态由 `ToolRunExecutor` 回调 `continuePlan` 回填步骤并继续后续步骤；同一回调重复到达不会重复执行
- 进程崩溃或补偿扫描把步骤任务判死后，`AgentRecovery` 会随补偿轮询把引用终态任务的计划回填并继续，不会永远停在 `running`
- 步骤状态随执行实时写回 `agent_runs.plan`，刷新后按落库状态恢复；失败的步骤返回可读错误，可重试
- 发送时读取当前选区，把 `mask_asset_id` 钉进所有带该参数的计划步骤；第一步执行后 revision 会变，后续步骤靠显式 id 继续使用同一张遮罩
- 规划模型不可用、返回未知工具或非法参数时不会污染会话：本轮落为 `failed` 或直接给出中文说明
- 流式发送把规划过程推给浏览器：`phase` 阶段文案、`thinking` 模型增量、`step` 已识别步骤，最后一条 `turn` 与普通接口返回同构；模型端点不支持流式时自动回退普通请求
- 流式响应使用 `fetch + ReadableStream` 解析（`EventSource` 不能带 POST 请求体）；规划在独立线程池执行，客户端断开不影响本轮落库

## 测试

```bash
./mvnw test
```

集成测试使用 `retouch_test` 库，需先执行 `docs/sql/init.sql`；素材与生成链路测试还需要本机 MinIO 与 Redis 在运行（不可用时自动跳过）。

Agent 质量评测随单元测试运行：`AgentQualityTest` 断言固定指令集的工具序列与参数合法性，`ImageQualityTest` 覆盖 alpha IoU、MAE、PSNR、contain 四项像素指标；全部走 Mock，不请求外部模型。

## 配置

- 默认 profile：`dev`，数据源在 `application-dev.yaml`
- 测试 profile：`test`，数据源在 `src/test/resources/application-test.yaml`
- 生产环境通过环境变量覆盖：`DB_USERNAME`、`DB_PASSWORD`、`JWT_SECRET`、`COOKIE_SECURE`、`APP_ENV`、`IMAGE_PROVIDER`、`IMAGE_MOCK_DELAY_MS`、`AGNES_API_KEY`、`AGNES_BASE_URL`、`AGNES_MODEL`、`AGNES_SIZE`、`AGENT_PROVIDER`、`AGENT_BASE_URL`、`AGENT_API_KEY`、`AGENT_MODEL`、`AGENT_TIMEOUT_SECONDS`、`REDIS_URL`、`QUEUE_STREAM`、`QUEUE_GROUP`、`QUEUE_CONSUMER`、`QUEUE_WORKER_ENABLED`、`QUEUE_RECOVERY_ENABLED`、`QUEUE_MAX_LENGTH`、`EXPORT_MAX_BYTES`、`MATTING_PROVIDER`、`U2NET_MODEL`、`U2NET_FALLBACK_MODEL`、`MATTING_THREADS`、`LIMITS_ENABLED`、`LOGIN_LIMIT_PER_5M`、`REGISTER_LIMIT_PER_HOUR`、`RUNS_LIMIT_PER_HOUR`、`MAX_ACTIVE_RUNS`

## 当前范围

- [x] Maven 依赖、配置分层、MySQL 数据源
- [x] Flyway `users` 表迁移
- [x] 统一错误响应 `{"detail":"..."}`
- [x] Spring Security + JWT + HttpOnly Cookie
- [x] 注册 / 登录 / 登出 / me
- [x] `/api/health`、Swagger
- [x] 认证集成测试与前端登录联调
- [x] `StorageService` 抽象 + MinIO 实现（桶自动创建、签名 URL、读写删测试）
- [x] Flyway `assets` 表迁移
- [x] 图片上传（格式/尺寸/像素校验）、素材列表/详情/素材库
- [x] 素材模块测试（探针单测 + 上传集成测试）
- [x] `ImageProvider` 接口 + Mock 实现（稳定占位图、进度回调、放大）
- [x] 画幅比例与尺寸体系（固定交付尺寸、cover 扩图、编辑尺寸适配）
- [x] Flyway `tool_runs` 表 + 单向状态机
- [x] Redis Streams 队列与 Worker 消费（终态幂等、执行锁、未 ACK 认领）
- [x] 队列断点恢复（锁占用不误 ACK、queued/running 补偿扫描、最多恢复 3 次）
- [x] Agent 计划补偿：同一轮补偿扫描把引用终态任务的步骤回填，计划不会永远停在 running
- [x] `POST /api/generations`、`POST /api/edits`、`POST /api/upscales`、`GET /api/runs/{id}`、`GET /events/runs/{id}` SSE
- [x] Mock 模式下创作页 → 进度 → 四宫格候选图全链路
- [x] Agnes 真实图像模型接入（文生图 / 图生图、比例映射、交付尺寸归一化）
- [x] 图生图与放大接口（异步任务、产物入库、真实 Agnes 图生图验证）
- [x] 画布文档模型（`LayerDocument / Layer / Transform`）与素材建初始文档
- [x] Flyway `edit_sessions`、`session_assets`、`edit_history` + 会话创建/列表/详情/改标题
- [x] 编辑历史（保留 20 条）、撤销/重做、重做分支截断与 revision 快照
- [x] 会话写入乐观锁（并发修改返回 409，异步写回冲突时不覆盖对方结果）
- [x] 画布工具接口（9 个纯文档工具）与前端 `EditorPage` 联调
- [x] 导出打包（画布合成 / 指定素材 + manifest），前端导出页可直接下载
- [x] Agent 工具注册表、画布摘要与 Mock/OpenAI 兼容规划器
- [x] 对话落库（`agent_runs`）、单步执行、多步确认、取消与重试
- [x] 编辑器左栏对话与计划卡片联调
- [x] 规划过程 SSE 流式（阶段 / 模型思考 / 已识别步骤实时可见，模型不支持时回退普通请求）
- [x] 工具执行外壳（参数校验、异步入队、会话写回）与 `GET /api/tools`；Agent 异步步骤续跑
- [x] 十一参调色与去背景（异步任务、写回图层、单图采用、Agent 调用）
- [x] U2Net ONNX 抠图（本地模型、推理失败自动降级、去背景与拆层共用）
- [x] AI 换背景、扩图与超分（拍平 / 写回 / 图片墙规则）
- [x] 选区接口（点选魔法棒 / 笔刷 / 追加 / 清除），Redis 24h TTL + revision 失效
- [x] 局部消除与替换（只合成遮罩内、跨层目标解析、成功后清除选区）
- [x] 选区钉入 Agent 多步计划，前端点选/笔刷/消除/替换联调
- [x] 拆层像素操作（抠图 / 打孔 / 外扩 / 本地补洞）与画布文档构造
- [x] 一键拆层（背景 + 主体、文字保留、重复拆层幂等）与 Agent 调用
- [x] 选区提升为图层（未拆层 / 已拆层写回、遮罩哈希幂等、成功后清除选区）
- [x] 渲染一致性测试（缩放 / 旋转 / 负缩放 / 透明度 / 文字居中与排除）
- [x] 计划落库前校验（步数、id、工具、参数、依赖、环）与坏计划整体拒绝
- [x] `needsApproval` 审批门控（单步与多步）与计划卡片「需确认」
- [x] 取消计划时撤销已排队任务；重复回调不重复执行
- [x] Agent 质量评测（工具序列 + alpha IoU / MAE / PSNR / contain）

教程第 1–10 章已完成，并补齐多实例消费者/执行锁/补偿选主、GHCR 发布与监控看板。后续可选：长期指标存储、全自动 CD。
