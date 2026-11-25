# 待办：编辑器画布与会话（教程第 4 章）

> 进度（2026-11-25）：第 3 章已提交 `20b8ccc`（素材、生成、编辑、放大、队列与 SSE）。
> M4.1 已完成：画布文档模型、`DocumentFactory`、`edit_sessions/session_assets/edit_history`（V4）与会话创建/列表/详情/改标题接口。
> M4.2 已完成：revision 递增、历史快照（保留 20 条）、撤销/重做与重做分支截断、`GET /history`。
> M4.3 已完成：9 个画布工具、`POST /exports`（画布合成 / 指定素材 + manifest）、前端编辑器与导出页联调。
> 本文档定义第 4 章的执行顺序、接口契约与验收标准；完成一项勾掉一项，每个里程碑单独提交。

## 目标

让画布文档成为唯一事实来源：会话、图片墙、历史、撤销/重做全部可用，前端 `EditorPage` 能直接联调。

**验收**：新建会话 → 手动移动/缩放图层 → 撤销 → 重做 → 刷新页面，画布结构完全一致；导出 zip 含 `manifest.json`。

## 不在本章范围

- Agent 对话与工具规划（第 5 章）
- 选区/遮罩的绘制算法（第 4.5 只做 revision 失效，完整选区在第 6 章）
- 拆层、营销图、投放尺寸（后续章节）

## 接口契约（前端已存在，后端按此实现）

`frontend/src/api/sessions.ts` 已定义好类型，后端字段一律 snake_case：

```text
POST   /api/sessions                   {current_asset_id, asset_ids?, title?} → SessionDetail
GET    /api/sessions                   → Session[]
GET    /api/sessions/{id}              → SessionDetail
PATCH  /api/sessions/{id}              {title?, current_asset_id?} → SessionDetail
GET    /api/sessions/{id}/history      → HistoryEntry[]
POST   /api/sessions/{id}/tools        {tool, params} → {run, session}
POST   /api/sessions/{id}/undo|redo    → SessionDetail
POST   /api/sessions/{id}/exports      {asset_ids} → zip
```

`SessionDetail = Session + {document, previous_document, assets, can_undo, can_redo}`。

---

## M4.1 画布文档与建会话（4.1–4.4）✅

### 4.1 文档模型 ✅

- 新建 `canvas/LayerKind.java`：`image`、`text`、`shape`
- 新建 `canvas/Transform.java`：`x, y, scaleX, scaleY, rotation`，`identity()` 返回全 0/1
- 新建 `canvas/Layer.java`：`id, kind, name, width, height, assetId, transform, opacity, visible, locked, sourceHash, text, fontSize, fill`
  - 反序列化缺省：`transform` 缺失用 `identity()`，`opacity` 缺失为 1，`visible` 缺失为 true
- 新建 `canvas/LayerDocument.java`：`width, height, layers`
  - `layers` 缺失为空列表；提供 `withLayers(List<Layer>)` 便于后续历史回滚
- 测试 `canvas/LayerDocumentTest`：JSON 反序列化缺字段时的默认值；序列化字段名为 snake_case

### 4.2 由素材建立初始文档 ✅

- 新建 `canvas/DocumentFactory.java`
- `static LayerDocument of(Asset asset)`：文档尺寸等于素材尺寸，生成一张锁定底图图层
  - 图层 `kind=image`、`name="底图"`、`width/height` 取素材、`assetId` 取素材 id、`transform=identity()`
  - `opacity=1`、`visible=true`、`locked=true`
- 测试 `canvas/DocumentFactoryTest`：尺寸一致、只有一个图层、锁定、transform 为 identity

### 4.3 数据模型与迁移 ✅

- 新建 `db/migration/V4__edit_sessions.sql`
  - `edit_sessions`：`id char(36)`、`user_id` FK users CASCADE、`title varchar(200)`、`original_asset_id`、`current_asset_id`、`revision int`、`history_seq int`、`document json`、`created_at/updated_at datetime(6)`
  - `session_assets`：`session_id` FK CASCADE、`asset_id` FK assets、`position int`、`created_at`；主键 `(session_id, asset_id)`，索引 `(session_id, position)`
  - `edit_history`：`id char(36)`、`session_id` FK CASCADE、`seq int`、`action varchar(48)`、`params json`、`result json`、`created_at`；唯一键 `(session_id, seq)`
- 新建实体 `session/EditSession.java`、`session/SessionAsset.java`、`session/EditHistory.java` + Repository
- 测试：Flyway 在测试库执行成功；仓库能按用户/会话查询

### 4.4 会话接口 ✅

- 新建 `session/SessionService.java`：
  - `create(userId, input)`：校验 `current_asset_id` 归属；`asset_ids` 至少包含当前图；同一事务写入 `edit_sessions` + `session_assets`（显式 position 0..n）；document 由 `DocumentFactory.of(currentAsset)` 生成；写一条 `create_session` 历史
  - `list(userId)`、`detail(userId, sessionId)`：返回 document、图片墙（按 position）、can_undo/can_redo
  - `patch`：改标题；切换当前图时校验归属并重建或恢复文档（4.5 细化）
  - 错误：素材不存在/越权返回 404「图片不存在」；会话不存在返回 404「会话不存在」
- 新建 `session/SessionController.java`：实现上表前四行
- 新建 DTO：`SessionCreateIn`、`SessionPatchIn`、`SessionOut`、`SessionDetailOut`、`HistoryOut`
- 测试 `SessionControllerTest`：
  - 创建会话 → 详情 document 尺寸与底图图层正确
  - 图片墙顺序稳定
  - 列表只返回自己的会话
  - 越权素材 404、未知会话 404、未登录 401
  - 参数校验：title 长度、asset_ids 去重

**M4.1 提交信息**：`feat: 画布文档模型与会话接口`

---

## M4.2 revision 与历史（4.5–4.7）✅

- [x] revision 在「切换当前图、画布变更」时递增（`applyEdit` 统一入口）；采用候选的调用方在 M4.3 工具接入时复用
- [x] 切换回同一张图时，判断是否被裁剪过，决定恢复历史文档还是用 `DocumentFactory` 重建
- [x] `edit_history` 每次可撤销编辑写一条：`seq`、`action`、`params.before`、`result`；只保留最近 20 条
- [x] `POST /undo` 恢复到 `params.before`；`POST /redo` 恢复到 `result`；新操作先删除 `seq > history_seq`
- [x] `GET /history` 返回最近记录（倒序），前端 `ActionLabels` 已覆盖动作名
- [x] 测试：切换当前图 → 撤销 → 重做；新操作截断重做分支；超过 20 条删最旧
- [x] 提交信息：`feat: 会话历史与撤销重做`

## M4.3 前端画布与导出（4.8–4.9）✅

- [x] `EditorPage` 接上会话列表/详情/工具调用/撤销重做/图片墙（前端已存在，后端按契约补齐）
- [x] `CanvasStage` 视口缩放平移、图层合成、绕中心旋转、透明度、前后对比滑杆（前端既有能力，浏览器联调通过）
- [x] 拖拽/缩放/旋转回填 `move_layer / scale_layer / rotate_layer`，节流与乐观更新在 `useSessionTools` 中完成
- [x] 后端工具接口：9 个纯文档工具，同步写 `edit_history`；`layer_id: null` 按未传处理（修复前端未选中图层时的 500）
- [x] 导出 `POST /api/sessions/{id}/exports`：`asset_ids` 为空时 Java2D 合成当前画布，否则打包会话内素材；zip 含 `manifest.json`，文件名走 `Content-Disposition`
- [x] 测试：前端 `npm run build` 通过；导出 zip 可解开且尺寸正确（裁剪后 320×240）；浏览器验证翻转 → 刷新 → 撤销 → 重做 → 导出下载
- [x] 提交信息：`feat: 编辑器画布联调与导出打包`

## 交付顺序

1. 4.1 + 4.2（纯模型，先写测试）
2. 4.3 迁移 + 实体
3. 4.4 会话接口（可先只做创建/列表/详情）
4. M4.2 历史与撤销重做
5. M4.3 前端联调与导出

## 风险与约定

- **JSON 默认值**：Jackson 3 反序列化 record 时缺字段传入 null，必须在紧凑构造器里兜底，否则旧前端缓存会炸。
- **position 稳定性**：图片墙必须显式写 position，不能依赖自增或返回顺序。
- **revision 单调**：任何画布/当前图变化都递增；撤销重做也要递增，避免旧选区误用。
- **文档体积**：每层只存元数据不存像素；`document` JSON 整份读写，不做路径更新。
- **提交粒度**：按 M4.1/M4.2/M4.3 提交，不把前端构建产物或临时脚本带进提交。
