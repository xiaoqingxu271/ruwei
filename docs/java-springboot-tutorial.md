# 用 Spring Boot + Java 重做入微（RUWEI）

> 基于本仓库 Python 版（FastAPI + LangChain/LangGraph + React/Konva）的架构，给出 Java 版从 0 到上线的完整教程大纲。
> 每一节都写清楚：**要做什么 → 关键类/接口 → 怎么验收**。

---

## 一、结论：能做，而且有几处会比 Python 版更干净

这个项目的技术难点从来不是语言，而是三件事：

1. **Agent 的工程化**：模型只负责出计划，服务端负责校验、排序、执行、断点恢复。
2. **图像管线**：图层文档、遮罩、合成、拍平、像素工具。
3. **异步任务与实时进度**：队列、状态机、SSE、幂等。

这三件事在 Java 里都有成熟方案。而且原项目的「Agent」并没有用到 LangGraph 的复杂图能力——`graph.py` 里只有 `plan → verify` 两个节点。Java 版不需要为了对标而引入图框架，直接写成两个服务方法反而更清楚。

**真正的工作量在图像算法，不在 AI 框架。** Python 有 Pillow/NumPy/rembg 的现成生态，Java 需要自己多写一些像素代码，并接 ONNX Runtime / OpenCV。代码量大约多 30%–50%，但类型安全、并发模型和工程质量会更好。

### 可行性一览

| 模块 | Java 方案 | 难度 | 说明 |
| --- | --- | --- | --- |
| Web API | Spring Boot 3.x + Spring MVC | 低 | 与原 FastAPI 路由一一对应 |
| 认证 | Spring Security 6 + JJWT + HttpOnly Cookie | 低 | 保持前端不改 |
| 数据层 | Spring Data JPA + Hibernate 6 + PostgreSQL | 低 | JSONB 用 `@JdbcTypeCode(SqlTypes.JSON)` |
| 迁移 | Flyway | 低 | 替代 Alembic |
| 对象存储 | MinIO Java SDK | 低 | 预签名 URL 原生支持 |
| 文生图 / 图像编辑 | `RestClient` 调 DashScope HTTP 接口 | 低 | 模型接口与语言无关 |
| Agent 规划 | Spring AI ChatClient + ToolCallback | 低 | 走 DashScope 的 OpenAI 兼容端点 |
| 计划编排 | 手写 `PlanValidator` + `PlanExecutor` | 低 | 不需要 LangGraph |
| 异步队列 | Redis Streams（消费者组 + XACK/XAUTOCLAIM） | 中 | 替代 ARQ；也可用 Redisson |
| 实时进度 | `SseEmitter` + Redis Pub/Sub | 低 | 替代 FastAPI StreamingResponse |
| 图片读写 | `BufferedImage` + `ImageIO` | 中 | WebP 需加 TwelveMonkeys 插件 |
| 像素调色 | `Graphics2D` / `RescaleOp` / `ConvolveOp` / 手写 LUT | 中 | 11 个参数要逐个实现 |
| 抠图 | ONNX Runtime Java + U2Net 模型 | 中 | 也可先做四角颜色兜底 |
| SAM 点选 | ONNX Runtime Java + encoder/decoder | **高** | 全项目最硬的移植点 |
| 局部修复 | OpenCV Java `Photo.inpaint` | 中 | 需打包 native 库，另有模糊兜底 |
| OCR 文字层 | Tess4J 或 RapidOCR ONNX | 中 | 可选项，第一版可跳过 |
| 前端 | 直接复用现有 React + Konva | 低 | 只需对齐接口字段与错误格式 |

**总判断：可以纯 Java 完成。** 如果目标是尽快出成品，也可以把 SAM/抠图做成 Python sidecar，Java 负责业务与 Agent；但教程按纯 Java 写，sidecar 作为降级方案在第七章说明。

---

## 二、技术栈对照表

| 能力 | Python 版 | Java 版 |
| --- | --- | --- |
| Web 框架 | FastAPI | Spring Boot 3.x（Spring MVC） |
| 参数校验 | Pydantic | JSON Schema + Jakarta Validation |
| ORM | SQLAlchemy Async | Spring Data JPA / Hibernate 6 |
| 迁移 | Alembic | Flyway |
| 认证 | PyJWT + bcrypt | Spring Security + JJWT + BCryptPasswordEncoder |
| 异步队列 | ARQ | Redis Streams 消费者组 |
| 进度推送 | Redis Pub/Sub + SSE | Redis Pub/Sub + `SseEmitter` |
| 对象存储 | boto3 (S3) | MinIO Java SDK |
| 模型接入 | LangChain / httpx | Spring AI + `RestClient` |
| Agent 编排 | LangGraph（2 节点） | 普通 Service + 状态机 |
| 图像处理 | Pillow / NumPy / OpenCV | BufferedImage / Graphics2D / OpenCV Java |
| 抠图 / SAM | rembg + onnxruntime | ONNX Runtime Java |
| OCR | RapidOCR | Tess4J / RapidOCR ONNX |
| 前端 | React 19 + Konva | **不变，直接复用** |
| 部署 | Docker 多阶段 + Compose | 同样 |

服务端依赖仍然是四件套：**PostgreSQL（业务数据）+ Redis（队列/缓存/消息）+ MinIO（图片）+ 模型 API**。不需要额外引入 RabbitMQ 或 Kafka。

---

## 三、Java 版的 6 个难点与对策

### 1. SAM 点选（最难）

原版通过 rembg 自带的 `sam` ONNX 会话做 encoder + decoder，首次点击算 embedding，后续只跑 decoder。

Java 版用 `ai.onnxruntime:onnxruntime` 加载同一套 ONNX 模型，自己实现：

- 预处理：按模型输入尺寸缩放、归一化、CHW 排布；
- encoder：整图只跑一次，结果按图片 SHA-256 做 LRU 缓存（容量 4）；
- decoder：点坐标变换后只跑 decoder，毫秒级返回 mask；
- 兜底：模型不可用时，按点画圆，保证交互不断。

**降级方案**：第七章 7.2 先做圆圈选区跑通全链路，7.2 后半段再接 ONNX；如果移植成本超预期，把 SAM 抽成独立 Python 服务，Java 通过 HTTP 调用。

### 2. 抠图（rembg）

用 U2Net ONNX 模型，输入缩放到 320×320，输出显著性图，再双线性放大回原尺寸做 alpha。没有模型时用「四角取色 + 容差」兜底，和原版 `_corner_matte` 一致。

### 3. 局部修复（inpaint）

OpenCV Java 的 `Photo.inpaint(src, mask, dst, radius, Photo.INPAINT_TELEA)` 可直接对标 `cv2.inpaint`。注意 `org.openpnp:opencv` 自带多平台 native，Docker 里要确认 glibc 版本。兜底方案：边界平均色铺底 + 多级高斯模糊。

### 4. 中文文字图层

Java 渲染文字需要字体文件。镜像里安装 `fonts-wqy-microhei`，或者把 Noto Sans CJK 打进资源目录，用 `Font.createFont(...)` 加载，避免服务器上没有中文字体导致方块字。

### 5. 队列幂等与断点恢复

ARQ 用 `job_id = run_id` 去重。Java 版用两层保证：

- `tool_runs.status` 终态直接跳过（消费前先查库）；
- Redis `SET lock:run:{id} NX EX 600` 防止同一 run 被两个消费者同时拿到；
- 计划执行状态全部落库，worker 重启后从 `agent_runs.plan` 继续。

### 6. 前端契约对齐

前端已经把接口当成契约（`src/api/*.ts`）。Java 侧要主动对齐：

- 全局 Jackson 用 `PropertyNamingStrategies.SNAKE_CASE`，避免每个 DTO 手写 `@JsonProperty`；
- 错误响应保留 `{"detail": "..."}` 结构，或同步改前端 `client.ts` 的 `formatDetail`；
- 认证继续用 HttpOnly Cookie，前端不需要改 token 逻辑；
- SSE 路径保持 `/events/runs/{id}`，Vite 代理不用动。

> 反过来说，**不要照搬**的地方：不要为了像 LangGraph 而引入图引擎；不要用 Pydantic 的思路做校验（Java 更适合 JSON Schema 驱动）；不要到处 `CompletableFuture`——开虚拟线程后，同步写法就是正确答案。

---

## 四、Java 版工程结构

建议先用**单模块**，包边界清楚即可；等做完再拆多模块（可作为扩展点）。

```
ai-retouch-java/
├── pom.xml
├── src/main/java/com/retouch/
│   ├── RetouchApplication.java
│   ├── common/          # 异常、统一响应、工具类
│   ├── config/          # 配置属性、Jackson、虚拟线程、Web
│   ├── security/        # SecurityConfig、JwtService、Cookie 过滤器
│   ├── auth/            # 注册登录、User
│   ├── storage/         # StorageService、MinIO 实现、签名 URL
│   ├── asset/           # 素材、上传、图片探针
│   ├── canvas/          # LayerDocument、Layer、Transform、拍平渲染
│   ├── session/         # 会话、图片墙、历史、撤销重做
│   ├── tool/            # ToolSpec、注册表、执行外壳、tool_runs
│   │   └── handler/     # canvas/retouch/region/layers/enhance/...
│   ├── edit/            # 像素、遮罩、拆分、修复、OCR
│   ├── provider/        # ImageProvider、Mock、DashScope
│   ├── agent/           # 规划、Schema、校验、计划执行
│   ├── queue/           # Redis Stream 生产/消费
│   ├── event/           # Redis Pub/Sub、SSE Hub
│   ├── selection/       # 选区、SAM
│   └── export/          # 打包导出
├── src/main/resources/
│   ├── application.yml
│   ├── db/migration/    # Flyway
│   └── fonts/           # 可选：内置中文字体
└── frontend/            # 复用现有 React 工程
```

生产环境同一个镜像起两个角色：

- `app`：Web API + SSE；
- `worker`：只跑队列消费者（`--spring.profiles.active=worker`，关闭 Web 容器）。

本地开发可以一个进程全开，少开一个终端。

---

## 五、10 章教程大纲

> 每章结尾都有验收标准。建议严格按顺序做，前一章不验收不进入下一章。

---

### 第 1 章 项目总览

**本章目标**：先看清全貌，知道每一章在整个链路里的位置，避免「照着写但不知道为什么」。

1. **1.1 成品演示与一次修图的完整链路**
   从「上传/生成图片 → 新建会话 → 说一句话 → 规划 → 确认 → 执行 → 画布更新 → 导出」走一遍。产出：一张链路时序图。

2. **1.2 从 8 大能力反推系统模块**
   文生图、画布编辑器、自然语言修图、21 种工具、区域选择、局部编辑、图层拆分、多步计划，各自落到哪些包。产出：能力—模块对照表。

3. **1.3 总体架构：Web、Worker、PG、Redis、MinIO、模型服务**
   明确哪些请求是同步的、哪些必须异步、哪些状态放 Redis、哪些必须落库。产出：部署架构图。

4. **1.4 Python 技术栈到 Java 技术栈的逐项映射**
   按上面的对照表讲清楚每个替代方案的理由，特别是「为什么不需要 LangGraph」。

5. **1.5 Java 版的三个关键设计**
   - Schema 单一事实来源：一份工具定义同时生成模型签名、服务端校验、前端元数据；
   - 阻塞式代码 + 虚拟线程：图片处理和模型调用都写成同步，靠 `spring.threads.virtual.enabled=true` 提并发；
   - 计划即断点：`agent_runs.plan` 落库，重启可续跑。

6. **1.6 代码结构与包划分**
   按上面的结构建空包，写一句每个包的职责。产出：可编译的空工程骨架。

7. **1.7 环境准备与最短跑通路径**
   JDK 21、Maven、Docker、Node 20+、百炼 API Key（可选）。先确认 Mock 模式能跑通，再谈真实模型。

**验收**：能用自己的话讲清楚「一句话修图」经过了哪些服务、哪些表、哪些 Redis key。

---

### 第 2 章 项目搭建和用户认证

**本章目标**：工程能启动、数据库能迁移、用户能注册登录、前端能带着 Cookie 调通。

1. **2.1 Maven 工程初始化与依赖清单**
   Spring Boot 3.x、Web、Validation、Security、Data JPA、Data Redis、Actuator、Flyway、PostgreSQL、JJWT、MinIO、ONNX Runtime、OpenCV、springdoc。用 `dependencyManagement` 锁版本。产出：`mvn -q compile` 通过。

2. **2.2 Docker Compose 启动 PostgreSQL / Redis / MinIO**
   端口建议沿用原项目：PG 7311、Redis 7312、MinIO 7313/7314。加 healthcheck。产出：`docker compose up -d` 后三个服务健康。

3. **2.3 配置分层与类型安全配置**
   `application.yml` + `application-dev.yml` + 环境变量；用 `@ConfigurationProperties(prefix="app")` 绑定数据库、Redis、S3、JWT、模型、Provider 开关。全局 Jackson 设为 `SNAKE_CASE`，对齐前端。

4. **2.4 Flyway 迁移与初始表结构**
   建 `users`、`assets`、`edit_sessions`、`session_assets`、`edit_history`、`tool_runs`、`agent_runs`。枚举用 varchar 存值，时间统一 `timestamptz`。产出：启动即自动迁移。

5. **2.5 实体基类、JSONB 映射与审计字段**
   `UUID` 主键、`created_at`；`document`、`params`、`result`、`plan` 用 `@JdbcTypeCode(SqlTypes.JSON)` 映射为 `JsonNode` 或 `Map`。产出：存取 JSONB 不丢字段。

6. **2.6 统一错误响应与全局异常处理**
   `@RestControllerAdvice` 把业务异常映射为 `{"detail": "..."}`，校验异常取第一条并翻译成中文。前端 `client.ts` 可以直接复用。

7. **2.7 注册登录：BCrypt + JWT 写入 HttpOnly Cookie**
   `AuthController`：register / login / logout / me；Cookie 设 `HttpOnly`、`SameSite=Lax`、生产环境 `Secure`。产出：`curl -c cookies.txt` 能拿到会话。

8. **2.8 Spring Security 过滤器链与当前用户解析**
   放行 `/api/auth/**`、`/api/health`、静态资源；其余走 `JwtCookieFilter`；提供 `@CurrentUser` 参数解析器或 `@AuthenticationPrincipal`。产出：未登录返回 401，登录后可访问 `/api/auth/me`。

9. **2.9 Swagger、健康检查与前端登录联调**
   springdoc 暴露 `/api/docs`；`/api/health` 检查 DB、Redis、MinIO 三项；Vite 代理指向 Java 的 7302 端口，前端登录页直接可用。

**验收**：前端 `AuthPage` 不改代码，能注册、登录、刷新后仍保持登录；Swagger 能看到全部认证接口。

---

### 第 3 章 对象存储和 AI 文生图

**本章目标**：打通「上传/生成 → 存 MinIO → 异步任务 → SSE 进度 → 前端拿到候选图」的第一条完整链路。

1. **3.1 StorageService 抽象与 MinIO 实现**
   `put/get/delete/signedUrl` 四个方法；启动时确保 bucket 存在。产出：单测能写读删一张 PNG。

2. **3.2 图片探针：尺寸、格式、透明通道**
   `ImageProbe` 用 `ImageIO` 读宽高、格式、是否有 alpha；WebP 通过 TwelveMonkeys 插件支持。产出：上传任意图片能写对 `assets` 元数据。

3. **3.3 上传接口与 assets 表**
   `POST /api/assets`（multipart）；校验大小与类型；生成 `storage_key`；落库 `kind/source/width/height/size_bytes/has_alpha`。产出：返回素材 DTO + 可用于画布的签名 URL。

4. **3.4 预签名 URL 与内外网地址**
   服务端用内网 endpoint（`http://minio:9000`），浏览器用公网/本机 endpoint（`S3_PUBLIC_ENDPOINT`）。这是部署时最容易踩的坑，单独讲。

5. **3.5 ImageProvider 接口与 Mock 实现**
   `generate/edit/upscale` 三个方法；Mock 用提示词哈希生成稳定占位图，带进度回调。产出：没有 API Key 也能跑全流程。

6. **3.6 DashScope 适配器：文生图、图像编辑、错误码**
   文生图走异步任务（`X-DashScope-Async` + 轮询任务状态）；图像编辑走同步接口；结果 URL 24 小时过期，必须立刻下载转存。用 `RestClient` + 虚拟线程，不引入 WebClient。

7. **3.7 比例与尺寸体系**
   `Ratio` 枚举（1:1、4:5、3:4、9:16、16:9）与固定像素尺寸；编辑接口边长限制 [512, 2048] 的适配函数。产出：任意比例都能生成合法尺寸。

8. **3.8 tool_runs 任务表与状态机**
   `queued → running → succeeded/failed/canceled`；记录 progress、stage、params、result、error、started_at、finished_at。状态机只允许单向流转。

9. **3.9 Redis Streams 任务队列与 Worker 消费**
   `XADD` 投递 runId；消费者组 `XREADGROUP`；成功后 `XACK`；崩溃消息用 `XAUTOCLAIM` 捞回；消费前查 `tool_runs.status` 做幂等。补充说明 Redisson `RReliableQueue` 的替代写法。

10. **3.10 SSE 进度推送与创作页联调**
    `GET /events/runs/{id}`：先订阅 Redis 再发快照，避免两步之间结束导致空等；15 秒心跳；10 分钟上限；终态自动关闭。前端 `useRun` 不改。

**验收**：Mock 模式下输入提示词，四宫格依次出现候选图，进度条实时变化；刷新页面后能从快照恢复；同一 run 重复投递不会执行两次。

---

### 第 4 章 编辑器画布和会话管理

**本章目标**：画布文档成为唯一事实来源；会话、历史、撤销重做全部可用。

1. **4.1 画布文档模型：LayerDocument / Layer / Transform**
   `LayerDocument{width,height,layers}`；`Layer{id,kind,name,width,height,assetId,transform,opacity,visible,locked,text,fontSize,fill}`；`Transform{x,y,scaleX,scaleY,rotation}`。Java 用 record + Jackson，注意默认值。

2. **4.2 由素材建立初始文档**
   `DocumentFactory.of(asset)` 生成一张锁定的底图图层。产出：新建会话时 document 正确落库。

3. **4.3 会话与图片墙的数据模型**
   `edit_sessions`（original/current asset、revision、history_seq、document）；`session_assets`（sessionId + assetId + position）。同一事务插入时用显式 position 保证顺序稳定。

4. **4.4 会话创建、列表、详情接口**
   `POST/GET /api/sessions`、`GET /api/sessions/{id}`；详情返回 document、图片墙、当前图、撤销/重做可用性、上一版文档（用于对比）。

5. **4.5 revision 语义与当前图切换**
   revision 在「采用候选、切换图片墙、画布变更」时递增；旧 revision 的选区与遮罩自动失效。切换回同一张图时，判断是否被裁剪过，决定恢复历史文档还是重建。

6. **4.6 编辑历史与快照**
   每次可撤销编辑写一条 `edit_history`：`seq`、`action`、`params.before`、`result`。只保留最近 20 条，超出删除最旧。

7. **4.7 撤销 / 重做与分支截断**
   `undo` 恢复到 `params.before`；`redo` 恢复 `result`；新操作先删除 `seq > history_seq` 的重做分支。产出：连续操作后撤销/重做状态正确。

8. **4.8 前端 Konva 画布：视口、图层合成、对比滑杆**
   复用 `CanvasStage.tsx`：缩放平移、图层按顺序绘制、旋转绕中心、透明度、前后对比裁剪显示。产出：画布与后端 `flatten` 结果像素级接近。

9. **4.9 图层手动变换与导出打包**
   拖拽/缩放/旋转回填 `scale_layer/move_layer/rotate_layer`；导出打包当前画布或选中素材，附 `manifest.json`。产出：下载的 zip 能解开且图片正确。

**验收**：新建会话 → 手动移动/缩放图层 → 撤销 → 重做 → 刷新页面，画布结构完全一致；导出 zip 含 manifest。

---

### 第 5 章 Agent 对话框架

**本章目标**：一句话进来，得到一份「可执行、已校验」的工具计划，并能用中文回复用户。

1. **5.1 规划模型接入：Spring AI ChatClient**
   DashScope 的 OpenAI 兼容端点；`temperature=0`；配置 `planner-model`。产出：能发一条消息拿到文本回复。

2. **5.2 ToolSpec：界面与 Agent 共用的单一事实来源**
   `ToolSpec{name,label,description,paramsSchema,handler,queued,sessionRequired,needsApproval,agentHidden,detailLabel}`。注册表 `ToolRegistry` 启动时收集所有 `@Component` 工具。新增工具只改一处。

3. **5.3 JSON Schema 生成与参数模型**
   用 Jackson 注解 + Schema 生成器（或 Spring AI 的 `JsonSchemaGenerator`）从参数 record 生成 schema；`agentHidden` 字段从 schema 中移除；同一份 schema 用于模型函数签名和服务端校验。产出：加一个字段，三处自动同步。

4. **5.4 画布摘要：给模型的最小上下文**
   `CanvasBrief.describe(session)`：画幅、图层列表（id/名字/显隐/文字摘要）、当前图格式与 alpha、是否有选区、revision。只给决策必需的信息，不塞像素。

5. **5.5 一轮对话的落库与状态**
   `agent_runs`：goal、reply、plan、status、revision、error。多步计划先停住等确认；单步直接执行；无计划则直接成功回复。

6. **5.6 工具调用解析与服务端复述**
   把模型的 tool_calls 转成 `{tool, params}`；服务端统一生成中文回复（「将按以下步骤执行：…」），避免模型自由发挥。

7. **5.7 agent_hidden 参数与服务端注入**
   `mask_asset_id`、`revision`、`seed` 这类参数不暴露给模型，由服务端从当前会话/选区填入；模型只负责点名图层和描述意图。

8. **5.8 Mock 规划器：无 Key 也能开发**
   用关键词规则返回固定计划（「换背景」→ `replace_background`），保证第 6–9 章不依赖真实模型。产出：CI 里也能跑端到端。

9. **5.9 异常、超时与兜底话术**
   模型不可用、返回非法 JSON、调用超时分别给用户可读的提示；日志带 sessionId/turnId；失败不污染会话状态。

10. **5.10 对话 UI 与消息流**
    复用 `AgentConversation.tsx`：用户消息、AI 回复、计划卡片、加载态；发送后轮询/SSE 刷新。

**验收**：发送「把背景换成海滩」，得到 `replace_background` 的单步计划并开始执行；发送复杂指令，得到多步计划但不自动执行。

---

### 第 6 章 编辑工具

**本章目标**：把「同步改文档」和「异步改像素」两类工具都跑通，界面与 Agent 共用一套注册表。

1. **6.1 执行外壳：状态流转、异常兜底、结果落库**
   `ToolExecutor.execute(run)`：start → handler → record → finish；业务异常转失败，未知异常记日志并回滚；结束后回调 `PlanExecutor.continuePlan`。

2. **6.2 参数校验与用户可读错误**
   先按 JSON Schema 校验，再把字段名翻译成中文；界面调用与 Agent 调用走同一条路径。

3. **6.3 去背景工具（U2Net ONNX + 四角兜底）**
   读取目标图层 → 推理 → 写回新素材；失败时用四角颜色抠图。产出：白底商品图能抠干净。

4. **6.4 十一参调色：Java 像素实现**
   亮度、对比度、高光、阴影、色温、色调、饱和度、自然饱和度、锐化、清晰度、晕影。用 LUT + `ConvolveOp` + 逐像素循环；先做 8 位 sRGB，够用。

5. **6.5 画布变换工具组**
   裁剪（比例/归一化矩形）、水平/垂直翻转、绝对/相对缩放、旋转、移动、透明度、显隐、层级（top/bottom/up/down）。全部只改 `LayerDocument`，同步执行，不走队列。

6. **6.6 文字图层工具**
   `set_layer_text`：改文案、字号、颜色；未指定图层时取最上层可见文字层；非文字层报可读错误。

7. **6.7 AI 工具：换背景、扩图、超分**
   换背景：未拆层写回背景层，已拆层只进图片墙；扩图：按目标比例算 cover 尺寸，同时改画幅；超分：2x/4x，保持构图。

8. **6.8 结果写回与拍平规则**
   `writeLayerImage`：多层时只改指定层、不拍平、不切当前图；单图时同步 `adopt_asset_id`。拍平时按文档顺序、旋转、透明度合成。

9. **6.9 工具元数据接口与前端工具栏**
   `GET /api/tools` 返回 label、description、参数 schema、是否需要会话/审批；前端工具栏据此渲染，新增工具无需改前端。

**验收**：工具栏能调用 8 个画布工具并立即生效；Agent 能调用调色、去背景、换背景；工具失败时 UI 显示中文原因且画布不变。

---

### 第 7 章 区域选择和局部编辑

**本章目标**：点一下/涂一笔就能选中物体，并且只改选区内。

1. **7.1 选区模型：Redis 存储、TTL、revision 失效**
   key `selection:{sessionId}`，值 `{revision, maskAssetId, markers}`，TTL 24h；revision 不匹配直接视为无选区；画幅变化时判失效。

2. **7.2 SAM 点选：ONNX Runtime 接入与 embedding 缓存**
   encoder 整图一次、decoder 每次点击；按图片哈希做 LRU（容量 4）；预处理/后处理与模型对齐；模型缺失时回退圆圈选区。这是全项目最硬的一节，允许分两次做。

3. **7.3 笔刷涂抹：栅格化、闭合填充、并集**
   归一化笔画 → 像素坐标；`Polygon` 填充 + 轮廓带兜底；与已有选区取并集；笔刷半径按短边比例。

4. **7.4 选区覆盖层与前端交互**
   后端返回半透明着色 PNG；前端 `SelectionOverlay` 叠加；点选/涂抹模式切换；首次进入点选前调用 `prepare` 预热 embedding。

5. **7.5 局部消除：遮罩外扩与背景修复**
   遮罩外扩几个像素，避免主体边缘残留；先本地 inpaint，再让模型修补衔接处；只合成遮罩内。

6. **7.6 局部替换：提示词模板与遮罩合成**
   选区版提示词强调「只改选中区域，选区外保持原样」；整层版强调「保持构图与透明区域」；结果用 `applyMasked` 合成（遮罩羽化 1–2px）。

7. **7.7 图层 × 选区：目标解析与交集**
   点名了 `layer_id` 就改该层；没点名就取选区覆盖的最上层图像；两者都有时取遮罩与该层的交集；交集为空报「选区没有覆盖到该图层」。

8. **7.8 选区钉入多步计划**
   一轮计划的多个步骤共用同一张遮罩：第一步执行后 revision 会递增，所以执行前把 `mask_asset_id`、`revision` 显式写进每一步参数。

9. **7.9 局部编辑的验收用例**
   点选人物 → 消除 → 背景自然；点选衣服 → 替换成红色 → 选区外不变；涂抹选区跨两个图层 → 只改最上层；画幅变化后旧选区返回 409。

**验收**：完成上述 4 个用例；SAM 不可用时圆圈兜底仍能走通全流程。

---

### 第 8 章 图层拆分和图层操作

**本章目标**：一张图拆成背景、主体、可选文字层，拆完每层都能独立操作。

1. **8.1 拆层流水线总览**
   拍平当前画布 → 抠主体 → 生成主体层 → 挖洞 → 修复背景 → 生成背景层 → 可选 OCR 文字层。已拆过直接返回，保证幂等。

2. **8.2 主体层与背景层生成**
   主体层保留透明通道，尺寸与画布一致；背景层锁定；图层顺序：背景在下、主体在上、文字最上。

3. **8.3 背景挖洞修复：先挖空再补**
   先把主体区域挖掉再交给模型修补，避免模型把主体又画回背景；遮罩外扩防止边缘残影；模型结果只在洞内合成。

4. **8.4 OCR 文字层与矢量字重绘**
   Tess4J（或 RapidOCR）识别文字框；从主体层挖掉文字、背景层填补；文字层用 Java 字体重绘，可改文案/字号/颜色。第一版可跳过，保留开关。

5. **8.5 图层提升与 source_hash 幂等**
   `promote_object_to_layer`：按遮罩抠出物体、裁到外接框、记录画布坐标；原位置补背景；`source_hash` 防止同一物体重复提升。

6. **8.6 拆分后的图层局部操作**
   背景层用「合成」；其他层用「打孔」；提升新物体时对已有层做同样处理，保持视觉不变。

7. **8.7 JSONB 持久化与切图恢复**
   document 整份存 JSONB；切到别的图再切回来，从历史记录里找该图上次的文档，找不到才重建。

8. **8.8 前端图层面板：显隐、锁定、排序、独立变换**
   复用 `LayerPanel.tsx`；每层显示缩略图、类型、显隐、锁定；支持上下移动、置顶置底；选中层才能变换。

9. **8.9 拍平渲染 flatten 与画布一致性**
   合成顺序、缩放、负缩放翻转、旋转绕中心、透明度、文字居中；与前端 Konva 的渲染参数逐项对齐，写一个像素对比测试。

**验收**：商品图一键拆层，得到背景+主体；主体可单独移动/调色，背景不动；勾选文字后出现文字层且文案可改；切图再切回图层结构不丢。

---

### 第 9 章 多步计划和人机协作

**本章目标**：复杂指令变成一份可校验、可确认、可取消、可重试、可断点恢复的计划。

1. **9.1 计划数据结构与状态枚举**
   step：`id/tool/params/dependsOn/runId/status/approved`；状态：pending/waiting/queued/running/succeeded/failed/canceled。默认后一步依赖前一步，最多 8 步。

2. **9.2 服务端校验：工具、参数、依赖、环**
   未注册工具拒绝；参数按 schema 校验；依赖补全为「上一步」；依赖不存在的步骤拒绝；Kahn 算法检测环；超长计划拒绝。

3. **9.3 拓扑执行器：ready / advance / settle**
   `ready` 找出依赖全部成功且未提交的步骤；`advance` 循环提交直到没有可推进的；`settle` 汇总整轮状态。同步工具当场完成，异步工具等回调。

4. **9.4 异步完成回调与后续推进**
   Worker 结束后回调 `continuePlan(run)`：把 run 状态写回对应 step，再推进后续步骤；先不提交，让同步的下一步与本次一起提交，避免前端看到中间态。

5. **9.5 确认、取消剩余、单步重试**
   多步计划默认等确认；确认把 waiting 步骤置为 pending 并标记 approved；取消把未开始的步骤置为 canceled 并撤销已排队任务；重试只重置最后一个失败步骤。

6. **9.6 需要审批的工具**
   `needsApproval` 的工具在计划中先进入 waiting，用户点确认才执行；适合高成本或不可逆操作。

7. **9.7 断点恢复与重复投递幂等**
   计划状态全部落库；worker 重启后从 `agent_runs.plan` 继续；同一 run 重复消费先查终态直接返回。

8. **9.8 计划卡片 UI**
   展示每一步的序号、工具名、状态、依赖连线；按钮：确认执行、取消后续、重试；运行中禁用重复点击。

9. **9.9 端到端验收：复杂指令全链路**
   例：「先把背景换成海滩，再降低饱和度，最后拆层」。验证：计划 3 步、依赖正确、确认后按序执行、任一步失败可重试、取消后剩余步骤不执行。

10. **9.10 Agent 质量评测：用例集与像素指标**
    固定输入图 + 指令集，断言工具序列、参数合法、输出尺寸；像素级指标：alpha IoU、MAE、PSNR、contain；Mock 模式进 CI。

**验收**：完成 9.9 的全链路；刷新/重启后计划能续跑；重复投递不重复扣费。

---

### 第 10 章 部署上线

**本章目标**：一条命令起全栈，能对外访问，出问题能查。

1. **10.1 多阶段 Dockerfile**
   第一阶段 Node 构建前端；第二阶段 Maven 构建后端；第三阶段 JRE 21 + 字体 + native 依赖（OpenCV/ONNX）；前端产物由 Spring Boot 同源托管。

2. **10.2 Compose profiles 与一键部署**
   `infra`（PG/Redis/MinIO）与 `deploy`（app/worker）；同一镜像两个角色；数据卷持久化。

3. **10.3 密钥与配置管理**
   JWT_SECRET 用 `openssl rand -hex 32`；数据库/MinIO 密码不入库；生产关闭 Mock；`S3_PUBLIC_ENDPOINT` 填公网地址。

4. **10.4 JVM 与连接池调优**
   容器内存感知（`-XX:MaxRAMPercentage`）；HikariCP 连接数与 worker 并发匹配；虚拟线程开关；上传大小与超时。

5. **10.5 Nginx 反代与 SSE 关缓冲**
   `/api` 与 `/events` 转发；`proxy_buffering off`、`proxy_read_timeout 3600s`、`X-Accel-Buffering: no`；大文件上传限制。

6. **10.6 数据库迁移与备份**
   启动时 Flyway 自动迁移；定时 `pg_dump`；MinIO 数据卷备份；恢复演练一次。

7. **10.7 日志、指标与告警**
   JSON 日志带 traceId；Actuator + Micrometer + Prometheus；关键指标：队列积压、任务失败率、模型耗时、SSE 连接数；Grafana 面板与告警规则。

8. **10.8 成本与限流**
   Mock 模式兜底；按用户限流（Redis 计数或 Bucket4j）；图片上传压缩；模型调用预算与超时；失败快速返回，不重试烧钱。

9. **10.9 上线检查清单与故障排查**
   检查项：端口、安全组、Cookie Secure、签名 URL 公网可达、字体、native 库、队列消费者、磁盘；常见故障：SSE 被缓冲、图片 403、worker 不消费、ONNX 加载失败。

**验收**：新服务器从零执行 `docker compose --profile deploy up -d --build`，注册 → 生成 → 编辑 → 拆层 → 导出全流程可用；重启后数据不丢。

---

## 六、里程碑与时间估算

| 阶段 | 内容 | 全职 | 业余（每天 2–3h） |
| --- | --- | --- | --- |
| M1 | 第 1–2 章：骨架 + 认证 + 迁移 | 2–3 天 | 1 周 |
| M2 | 第 3 章：存储 + 文生图 + 队列 + SSE | 4–5 天 | 1.5 周 |
| M3 | 第 4 章：画布 + 会话 + 历史 | 4–5 天 | 1.5 周 |
| M4 | 第 5–6 章：Agent + 工具 | 6–8 天 | 2 周 |
| M5 | 第 7 章：选区 + 局部编辑 | 5–7 天 | 2 周 |
| M6 | 第 8–9 章：拆层 + 多步计划 | 6–8 天 | 2 周 |
| M7 | 第 10 章：部署 + 压测 | 2–3 天 | 1 周 |

**合计**：全职约 4 周，业余约 8–10 周。前端复用可省掉 1/3 的工作量。

建议节奏：每完成一章就打一个 tag，保持「可运行」；第 3、5、7 章各留一个降级开关（Mock/圆圈/模糊修复），任何一步卡住都能继续往下走。

---

## 七、建议砍掉或延后的功能

原项目还有营销图、批量处理、评测集等模块，但它们不在上面的 10 章主线里：

| 功能 | 建议 |
| --- | --- |
| 营销图（`generate_marketing`） | 第 6 章之后作为「再加一个工具」的练习，半天 |
| 批量处理（`batch_process`） | 依赖队列和像素工具，第 9 章之后做，1–2 天 |
| 导出打包 | 第 4.9 已覆盖最小版 |
| OCR 文字层 | 第 8.4 做成开关，第一版可关 |
| SAM ONNX | 第 7.2 先圆圈兜底，跑通全链路后再攻 |
| 评测集 | 第 9.10 做最小版，够进 CI 即可 |

**第一版目标**：10 章主线全部跑通，Mock 模式可演示，真实模型可切换。**第二版**再加营销图、批量、OCR、评测。

---

## 附录 A：Maven 依赖清单（参考）

```xml
<!-- Web / 校验 / 安全 / 数据 -->
spring-boot-starter-web
spring-boot-starter-validation
spring-boot-starter-security
spring-boot-starter-data-jpa
spring-boot-starter-data-redis
spring-boot-starter-actuator

<!-- 数据库与迁移 -->
org.postgresql:postgresql
org.flywaydb:flyway-core
org.flywaydb:flyway-database-postgresql

<!-- JWT -->
io.jsonwebtoken:jjwt-api / jjwt-impl / jjwt-jackson

<!-- 存储 -->
io.minio:minio

<!-- 模型 -->
org.springframework.ai:spring-ai-starter-model-openai

<!-- 图像 -->
com.microsoft.onnxruntime:onnxruntime
org.openpnp:opencv
com.twelvemonkeys.imageio:imageio-webp
net.sourceforge.tess4j:tess4j          <!-- 可选 -->

<!-- 文档 / 指标 -->
org.springdoc:springdoc-openapi-starter-webmvc-ui
io.micrometer:micrometer-registry-prometheus

<!-- 测试 -->
spring-boot-starter-test
org.testcontainers:postgresql
org.testcontainers:junit-jupiter
```

> 版本以 Spring Boot 的 BOM 为准；Spring AI 单独锁版本。不要同时引入 WebFlux，SSE 用 MVC 的 `SseEmitter` 即可。

---

## 附录 B：Python 概念 → Java 类对照

| Python | Java |
| --- | --- |
| `LayerDocument` / `Layer` | `canvas.LayerDocument` / `canvas.Layer` |
| `ToolSpec` | `tool.ToolSpec`（record） |
| `services/tools.py` 执行外壳 | `tool.ToolExecutor` |
| `agent/graph.py` | `agent.AgentService` + `agent.PlanValidator` |
| `agent/plan.py` | `agent.PlanExecutor` + `agent.TopologicalSort` |
| `providers/base.py` | `provider.ImageProvider` |
| `queue.py`（ARQ） | `queue.RunQueue` + `queue.RunWorker` |
| `events.py`（Pub/Sub） | `event.RunEventPublisher` + `event.SseHub` |
| `services/selections.py` | `selection.SelectionService` |
| `edits/render.py`（Pillow） | `canvas.FlattenRenderer`（Graphics2D） |
| `edits/pixels.py` | `edit.PixelOps` |
| `edits/split.py` | `edit.SplitOps` |
| `edits/mask.py` | `edit.MaskOps` |
| `edits/segment.py`（rembg SAM） | `selection.SamSegmenter`（ONNX Runtime） |
| `storage.py`（boto3） | `storage.MinioStorageService` |

---

## 附录 C：每章结束时的自检问题

1. 这个模块的状态存在哪？重启后会不会丢？
2. 这一步失败了，用户看到什么？会不会留下半成品？
3. 同一个请求重复到达，会不会执行两次？
4. 前端刷新页面，能不能从服务端恢复？
5. 关掉真实模型（Mock），这条链路还能不能跑？

能答上这 5 个问题，再进入下一章。
