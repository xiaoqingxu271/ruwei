# 批量处理与导出 设计文档

日期：2026-11-30
状态：待确认
范围：批量处理页（`/batch`）的后端能力与导出，第一版不含投放尺寸

## 意图

「批量」页的前端已经完整实现（选图 ≤20、处理步骤、PNG/JPG、进度页、打包下载），但 `/api/batches` 后端完全缺失，页面被 `BATCH_READY=false` 置灰。本设计补齐后端，让用户一次提交多张图片、按同一套参数依次处理，并把结果打包成 ZIP 下载。

## 目标

- 一次提交 1–20 张图片，按顺序执行同一组处理步骤：去背景、换背景、调色、超分、扩图。
- 每张图的产物按所选格式（PNG / JPG，可同时）落库为普通素材（`kind=export`），可在图片墙预览、继续编辑、再次导出。
- 任务走现有 Redis Streams 队列，进度通过现有 SSE `/events/runs/{id}` 推送，支持取消、崩溃恢复、限流配额。
- 任务结束后可一键打包下载 ZIP，内含 `manifest.json`（操作参数、每张图的输入输出与错误）。
- 单张失败不影响整批，失败原因在结果页可见。

## 非目标

- 投放尺寸（`prepare_delivery_sizes`，1:1 / 4:5 / 9:16）——第二阶段，本版前端置灰该项。
- 营销图生成、OCR、评测集、批量 Agent 对话。
- 跨用户共享、任务重试 UI（失败项可在新任务里重新提交）。
- 并行处理图片（内存与显存优先，串行足够）。

## 反目标

- 不为每张图创建隐藏编辑会话。会话列表会被污染，且"每小时提交次数"会按 图片×步骤 消耗，批量 20 张 × 3 步直接触顶。
- 不把整批产物在内存里拼 ZIP。20 张 × 2 种格式可能数百 MB，必须流式打包。
- 不在前端逐张调用现有单图接口再打包。无法一次提交、无统一进度、配额按单步消耗，且跨源 ZIP 不可行。

## 约束

- `tool_runs` 已有队列、SSE、指标、锁、补偿与配额；`session_id` 允许为空（创作页生成即如此）。
- 所有像素入口必须走 `ImageWorkGuard`（4 并发、等待 30 秒 503）；放大像素上限走 `ImageOps.upscaleFits`（6000 万）。
- 读取素材边读边计数，不允许 `readAllBytes` 无上限。
- 测试 profile 强制 mock provider，测试不得请求外部模型。
- 提交粒度：一个可独立验证的模块一次提交，提交前 `./mvnw test`。

## 方案对比

**A. 单个批量任务 + 纯像素管线（选用）**
一次提交创建一个 `tool_runs`（`tool=batch_process`），处理器逐张读取素材、按顺序调用 `MattingService` / `ImagePixels` / `ImageProvider`，产物落库后流式打包。新增一张 `batch_items` 表记录逐项状态。
优点：共用队列/进度/取消/恢复/配额/指标；一次提交算一次配额；无会话污染；内存可控。
代价：`replace_background` / `expand_canvas` 需要从会话处理器里抽出不依赖画布的调用方式（纯字节 + provider）。

**B. 每张图建隐藏会话，复用会话工具**
复用全部处理器和导出，但需要给会话加 `hidden` 标记、过滤列表；每张图每个操作各投递一次队列消息，配额按次数消耗；失败重试与会话历史噪音大。否决。

**C. 前端逐张调用现有接口，客户端打包**
无后端工作量，但一次提交多张的处理语义、统一进度、服务端 ZIP 都做不到，配额按单操作消耗。否决。

## 设计

### 数据模型

复用 `tool_runs` 作为任务主体（`tool='batch_process'`，`session_id=NULL`）：

```json
params: {
  "asset_ids": ["..."],
  "operations": [{"tool": "remove_background", "params": {}}, ...],
  "formats": ["png", "jpg"]
}
result: { "succeeded": 18, "failed": 2 }
```

新增迁移 `V8__batch_items.sql`：

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | char(36) PK | |
| `run_id` | char(36) NOT NULL | FK `tool_runs(id)` ON DELETE CASCADE |
| `asset_id` | char(36) NOT NULL | FK `assets(id)` ON DELETE RESTRICT（V9），删除素材不能静默清空批次历史 |
| `position` | int NOT NULL | 提交顺序 |
| `status` | varchar(16) NOT NULL | pending / running / succeeded / failed |
| `error` | text NULL | 单张失败原因 |
| `outputs` | json NULL | `[{"asset_id":"...","format":"png"}]` |
| `started_at` / `finished_at` | datetime(6) NULL | |
| 唯一 | `(run_id, asset_id)` | 同批不重复处理同一素材 |
| 索引 | `(run_id, position)` | |

不新增 `batches` 表：列表、状态、进度都从 `tool_runs` 派生，避免两份状态漂移。

### API（与现有前端契约一致）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/batches` | `{asset_ids, operations, formats}` → 201 `Run` |
| GET | `/api/batches?limit=20` | 当前用户的批量任务，按时间倒序 |
| GET | `/api/batches/{id}` | `{run, items, created_at}`；items 含输入与输出素材（签名 URL） |
| GET | `/api/batches/{id}/export/preflight` | 下载前预检，成功 204；失败与导出一致返回 404/422 |
| GET | `/api/batches/{id}/export` | 流式 ZIP + `manifest.json` |
| POST | `/api/runs/{id}/cancel` | 取消排队/执行中的任务；终态任务原样返回（批量页复用） |

校验（创建时一次性完成，失败直接 4xx，不产生任务）：

- `asset_ids`：1–20 个、不可重复、全部属于当前用户（`AssetService.findForUser`）。
- `operations`：1–5 个且工具不可重复；`tool` 白名单为 5 个已实现工具；参数用 `ToolParamValidator` 按 `ToolRegistry` 的 schema 校验；拒绝 `mask_asset_id` / `revision` / `layer_id` 等会话专用参数，值为 `null` 的参数直接丢弃。
- `formats`：留空时默认 `png`；给定时子集 `{png, jpg}`。
- 配额：`RunQuotaService.check(userId)`，批量整体算一次任务。

### 执行

`BatchProcessHandler implements ToolHandler`（`tool=batch_process`）：

1. 读取 params；按 `position` 遍历 `batch_items`，用固定线程池做**有界并发**（`app.batch.concurrency`，默认 3，`BATCH_CONCURRENCY` 可覆盖；并发度 1 即串行）。
2. 已 `succeeded` 的项直接跳过（崩溃恢复重跑不重复产图）；已 `failed` 的项计入失败数，不再调用模型。
3. 标记 `running`，`runs.report(progress, "第 i/N 张：步骤名", null)`；每完成一张按已完成数上报，进度百分比只增不减（`ToolRun.report` 行锁 + `Math.max`）。
4. 读取输入素材（边读边计数，单张上限沿用 20 MB 上传上限）。
5. 按顺序执行操作，全部在字节层面：
   - `remove_background` → `MattingService.removeBackground`
   - `replace_background` → `ImageProvider.edit`，prompt 为「只替换背景，保持主体、光线和边缘不变。新背景：…」
   - `adjust_image` → `ImagePixels.adjust`
   - `upscale_image` → `ImageProvider.upscale`，像素上限由 Provider 内部的 `ImageOps.upscaleFits` 统一拒绝（不要绕过 Provider 直连）
   - `expand_canvas` → `Ratios.coverSize` 计算目标画幅，`ImageProvider.edit` 补全
6. 解码/合成统一包在 `ImageWorkGuard` 内。
7. 按 `formats` 重新编码（PNG 保留透明；JPG 以白底压平），`AssetService.createGenerated(user, data, AssetKind.export, AssetSource.tool)` 落库；产物上限 256 MB / 6000 万像素，不沿用上传的 20 MB / 5000 万像素。
8. 一个事务内写 `batch_items.outputs` 与 `status=succeeded`。
9. 单项异常：记 `failed + error`，继续下一张；恢复重跑时已 `failed` 的项直接计入，不重复调用模型。
10. 每张开始前及每一步操作前重新加载 run 状态：已取消则抛 `BatchCanceledException`，取消标记让排队中的图片直接退出，当前项保持 `running`，不标记失败。
11. 汇总：至少一张成功 → run `succeeded`；全部失败 → run `failed`，error 为「全部图片处理失败」。

取消沿用现有 `ToolRunService.cancel`，对外暴露 `POST /api/runs/{id}/cancel`；恢复沿用 `RunRecovery`（`running` 超 15 分钟且锁不存在回 `queued`），处理器靠第 2、9 步保持幂等。

### 导出

`GET /api/batches/{id}/export`：

- 校验归属（他人/不存在 404）、`tool=batch_process`（404）、任务终态且至少一项成功（422）；准备阶段失败都在写响应头之前抛出。
- `ZipOutputStream` 直接写响应体（`Content-Disposition` 用 RFC 5987 编码），边写边累计字节数：超过 `app.export.batch-max-bytes`（新增配置，默认 512 MB）立即中止并记录。
- 目录结构：
  - `images/<序号>-<源素材短 id>-<格式>.<ext>`
  - `manifest.json`：任务参数（operations/formats）、每项的源素材 id、输出文件、错误。
- 不落临时文件；客户端断开时中止流并记 debug 日志。
- 失败项跳过，不中断打包。

### 前端改动

- 移除 `BatchPage` 的 `BATCH_READY=false` 与相关分支；「投放尺寸」chip 置灰并提示「即将上线」，默认草稿不再包含它。
- `useBatches()` 打开历史列表；结果页展示每项输出缩略图与失败原因（API 已给 `items[].outputs`）。
- 步骤顺序固定按界面从上到下（`BATCH_STEPS`），同一组选择与点击先后无关。
- 结果页未完成时显示「取消任务」，调用 `POST /api/runs/{id}/cancel`。
- 打包下载先调预检接口，通过后用浏览器原生导航，ZIP 直接落盘；不再先读成 Blob（避免 512 MB 包进页面内存），预检失败仍能在页面内提示。

### 限额与内存

- 单批 ≤20 张、步骤 ≤5、格式 ≤2；默认 3 张并发（可配），单张处理完立即释放。
- 解码/合成走 `ImageWorkGuard`（4 个并发配额）；放大走 `ImageOps.upscaleFits`；导出流式。
- 并发度越高总耗时越短，但解码/合成的内存峰值同步上升；1 GB 容器下不建议超过 4。
- 批量任务占用一个队列消费者，锁租约按现有机制自动续期。

### 测试

- `BatchServiceTest`：归属校验、重复素材、工具白名单、参数校验、格式校验。
- `BatchProcessHandlerTest`：mock provider + 小图；5 种操作各自可用；单项失败不影响其它项；恢复重跑跳过已完成项。
- `BatchExportServiceTest`：ZIP 含 `manifest.json` 与所有成功项；未完成/零成功/超限被拒绝。
- `BatchProcessHandlerTest`：单项失败继续、恢复跳过成功/失败项、取消后停止整批。
- `GenerationServiceCancelTest` / `GenerationControllerTest`：取消排队/执行中任务、终态幂等、未登录 401。
- Web 层：创建/列表/详情/导出、未登录 401、他人任务 404。
- 前端 `npm run build` + mock 模式手动走一遍。

## 提交拆分

1. `feat(batch): 批量任务创建、队列执行与像素操作` —— 迁移、实体、服务、处理器、创建/列表/详情接口、测试、文档。
2. `feat(batch): 批量结果流式打包导出` —— 导出接口、manifest、大小上限、测试。
3. `feat(batch): 前端开启批量处理页` —— 移除置灰、投放尺寸置灰、结果预览；前端构建。
4. `fix(batch): 取消任务、恢复与产物上限` —— 取消接口与前端按钮、恢复跳过失败项、产物上限、批次校验加固；测试与文档同步。

每次提交前跑 `./mvnw test`（前端改动额外 `npm run build`）。

## 风险与未决

- `replace_background` / `expand_canvas` 在批量里直接以整图为输入，与编辑器内"已拆层拍平"效果一致，但不保留图层；符合批量产出预期。
- 产物 `source` 先用 `tool`，不新增枚举值，避免改动前端 `Asset` 契约；若后续要筛选批次，再加 `batch` 枚举与字段。
- 崩溃恰好发生在"资产已写入、`batch_items` 未更新"之间会产生一张孤立素材；概率极低，暂不处理，恢复后重跑该图。
- 批量耗时受图片数 × 操作数影响；默认 3 张并发是速度与 1 GB 内存的折中。大图（>20 MP）批次建议把 `BATCH_CONCURRENCY` 降到 1–2，避免解码/合成峰值叠加。
