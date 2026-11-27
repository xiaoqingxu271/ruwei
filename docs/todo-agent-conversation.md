# 待办：Agent 对话框架（教程第 5 章）

> 进度（2026-11-25）：第 4 章已提交 `8c63926`（画布工具、导出打包、前端联调）。
> M5.1 已完成：工具注册表、画布摘要、Mock/OpenAI 兼容规划器。
> M5.2 已完成：`agent_runs` 落库、单步执行、多步确认/取消/重试、对话接口与前端联调。
> 真实规划模型已用 GLM-5.3-Flash（SCNet OpenAI 兼容端点）验证：单步立即执行、多步返回两条待确认步骤并在确认后依次落库。
> 本文档定义第 5 章的范围、接口契约与验收标准；每个里程碑单独提交。

## 目标

用户在编辑器左栏发一句中文指令，后端产出一份**已校验**的工具计划：

- 单步计划直接执行，返回执行结果；
- 多步计划先停住，等用户点「执行计划」后再逐步执行；
- 无法规划时返回可读的中文提示，不污染会话状态；
- 无模型 Key 时用 Mock 规划器，保证 CI 与本地开发可跑通。

**验收**：发送「水平翻转」→ 立即执行并写历史；发送「先水平翻转再旋转90度」→ 返回两步计划且不执行，确认后两步依次执行；刷新页面后对话与步骤状态保持。

## 不在本章范围

- `replace_background`、`remove_background`、`upscale_image`、`split_layers` 等像素/生成工具（第 6、8 章）
- 选区、遮罩与 `mask_asset_id` 注入（第 6、7 章）
- 多轮上下文记忆（本章每轮只看当前指令 + 画布摘要）

## 接口契约（前端已存在）

`frontend/src/api/agent.ts` 已定义好类型，后端字段一律 snake_case：

```text
GET  /api/sessions/{id}/messages                     → Turn[]
POST /api/sessions/{id}/messages          {text}     → Turn（201）
POST /api/sessions/{id}/messages/stream   {text}     → SSE（phase/thinking/step/turn/error）
POST /api/sessions/{id}/messages/{tid}/confirm       → Turn
POST /api/sessions/{id}/messages/{tid}/cancel        → Turn
POST /api/sessions/{id}/messages/{tid}/retry         → Turn
```

```text
Turn = {id, revision, goal, reply, status, error, created_at, steps}
PlanStep = {id, tool, label, depends_on, run_id, status}
```

`status` 复用任务状态：`queued / running / succeeded / failed / canceled`；步骤另有 `pending / waiting`。

## 关键决策

1. **规划模型走 OpenAI 兼容 Chat Completions，不引入 Spring AI**
   - 配置 `app.agent.provider=mock|openai`；`openai` 未配置 Key 时自动回退 Mock。
   - 用现有 `RestClient`（与 `AgnesImageProvider` 同一套做法），避免为单一调用引入 Spring AI 依赖。
   - 真实端点默认 DashScope 兼容模式，Key 只放 `local.properties` 或环境变量。
2. **工具注册表是界面与 Agent 的单一事实来源**
   - 第 4 章的 9 个纯文档工具登记为 `ToolSpec`，含名称、标签、描述、参数 JSON Schema、对 Agent 隐藏的参数。
   - 服务端校验与模型函数签名共用同一份 schema；`scale_layer` 的 `x/y` 对模型隐藏。
3. **计划执行复用 `SessionToolService`**
   - 每个步骤仍创建一条 `tool_runs` 并写 `edit_history`，不另造执行通道。
   - 所有现有工具同步完成，因此确认后按顺序执行即可；异步工具的续跑留给第 6 章。
4. **Mock 规划器只规划已注册工具**
   - 支持翻转、旋转、缩放、透明度、显隐、排序、裁剪、移动等关键词。
   - 未实现的能力（如换背景）返回「还在开发中」，不生成会失败的假计划。

---

## M5.1 工具注册表、画布摘要与规划器 ✅

- [x] `agent/tool/ToolSpec`：`name/label/description/schema/agentHidden/variants`；`agentSchema()` 移除隐藏参数
- [x] `agent/tool/ToolRegistry`：登记 9 个文档工具，提供 `specOf / labelOf`
- [x] `agent/tool/CanvasBrief`：画幅、图层列表（id/名字/文字摘要/隐藏）、修订号、当前图格式与 alpha、无选区提示
- [x] `agent/Planner` 接口：`PlanResult{reply, calls}`；`PlannerUnavailableException`
- [x] `agent/MockPlanner`：关键词规则、复合指令拆多步、未知指令兜底
- [x] `agent/OpenAiPlanner`：函数调用请求体、tool_calls 解析、异常兜底
- [x] `config/AgentProperties` + `agent/AgentConfig`：mock/openai 切换，缺 Key 回退 Mock
- [x] 测试：工具 schema 隐藏 `x/y`、翻转标签、画布摘要字段、Mock 单步/多步/兜底、OpenAI 请求体与解析
- [x] 提交信息：`feat: Agent 工具注册表与规划器`

## M5.2 对话落库与计划执行 ✅

- [x] `db/migration/V5__agent_runs.sql`：`agent_runs(id,user_id,session_id,revision,goal,reply,plan,status,error,created_at)`
- [x] `agent/AgentTurn` 实体 + Repository；`plan` 以 JSON 整份读写
- [x] `agent/AgentPlan`：计划装配（链式依赖、最多 8 步）、汇总状态、中文复述
- [x] `agent/AgentService`：
  - `send`：规划 → 单步立即执行 / 多步 `queued` 等确认 / 无计划直接成功
  - `confirm`：仅 `queued` 可确认；逐步执行并回填 `run_id/status`
  - `cancel`：取消 `pending/waiting` 步骤
  - `retry`：仅 `failed` 可重试未完成的步骤
  - 规划器不可用、非法工具、工具执行失败都落成 `failed` + 可读 `error`
- [x] `agent/AgentController` + `MessageIn / TurnOut / PlanStepOut`
- [x] 异常映射：对话不存在 404、不可确认/取消/重试 409
- [x] 测试 `AgentConversationTest`：单步执行、多步确认、取消、未知指令、失败重试、列表顺序、404/409、未登录
- [x] 前端浏览器联调：单步、多步确认、刷新保持
- [x] 更新 README 与本文档
- [x] 提交信息：`feat: Agent 对话与多步计划执行`

## M5.3 规划过程 SSE 流式 ✅

浏览器不再等整段规划返回才看到反应：发送后立刻拿到流式响应，模型的思考/说明逐字出现，
已识别的步骤边规划边列出，最后一条事件携带与普通接口相同的 `Turn`。

- [x] `POST /api/sessions/{id}/messages/stream`（`text/event-stream`，请求体同普通发送）
  - 事件：`phase`（阶段文案）、`thinking`（模型输出增量）、`step`（已识别步骤）、
    `turn`（最终 Turn）、`error`（失败文案）
  - 会话不存在时在建立流之前返回 404；鉴权沿用 Cookie。
- [x] `Planner.plan(goal, brief, PlanListener)`：默认忽略进度，Mock 无需改动
- [x] `OpenAiPlanner`：请求带 `stream=true`，按 `data:` 行累积 content / reasoning_content
  与 `tool_calls` 参数分片；端点不支持流式时自动回退普通请求
- [x] `AgentService.send(..., PlanListener)`：规划前、整理步骤、执行每一步时推送阶段
- [x] `AgentStreamService`：独立线程池执行阻塞规划，15 秒心跳、2 分钟上限；客户端断开不影响落库
- [x] 前端 `fetch` + `ReadableStream` 解析 SSE（EventSource 不能发 POST），
  思考尾部最多保留 2000 字符；最终 `turn` 事件直接写入 TanStack Query 缓存
- [x] `JwtCookieFilter` 在异步派发时重新读取 Cookie，避免 SSE 完成时 SecurityContext 为空
- [x] 测试：流式 delta 累积、流式接口返回最终 Turn、外来会话 404

## 风险与约定

- **事务边界**：Agent 不包大事务，复用 `SessionToolService.invoke` 的独立事务；工具失败只影响该步骤。
- **计划即断点**：步骤状态实时写回 `agent_runs.plan`，刷新后按落库状态展示与续跑。
- **模型不自由发挥**：工具名与参数一律服务端校验；回复优先用服务端生成的中文复述。
- **Key 不落库**：规划 Key 只来自环境变量或 `local.properties`；测试 profile 强制 `agent.provider=mock`。
