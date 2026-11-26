# 待办：多步计划与人机协作（教程第 9 章）

> 进度（2026-11-26）：第 9 章 M9.1–M9.3 已按里程碑提交，M9.4 验收见文末。
> 本文档补齐第 9 章尚未落地的部分；每个里程碑单独提交。

## 目标

在已有「计划装配 + 确认/取消/重试 + 异步续跑」之上，补齐教程第 9 章的人机协作能力：

- 计划在落库前做整体校验：工具已注册、参数合法、依赖存在、无环、不超过 8 步；
- `needsApproval` 工具真正进入待确认状态，单步与多步都在用户确认后才执行；
- 取消计划时同时撤销已排队的任务；
- 固定评测集断言 Agent 的工具序列、参数合法性与像素指标，Mock 模式进 CI；
- 断点续跑与重复回调不重复执行。

**验收**：单步「换背景」先出计划卡片、点确认才执行；多步计划中 `replace_background` 显示「待确认」，确认后按序执行；取消后排队任务被撤销；重复回调不产生第二次编辑；评测集全绿。

## 现状与缺口

| 教程小节 | 现状 | 本章动作 |
| --- | --- | --- |
| 9.1 计划数据结构 | 已有 `id/tool/params/depends_on/run_id/status` | 补 `approved` 字段与 `waiting` 语义 |
| 9.2 服务端校验 | 仅校验工具已注册、步数上限 | 补参数、依赖存在性与环检测 |
| 9.3 拓扑执行器 | 线性按序执行 + `settle` | 保持线性；校验器为并发依赖预留 |
| 9.4 异步回调续跑 | 已有 `continuePlan` | 补重复回调幂等测试 |
| 9.5 确认/取消/重试 | 已有 | 取消时撤销已排队 run |
| 9.6 需要审批的工具 | `needsApproval` 只是元数据 | 计划门控 + 前端「待确认」展示 |
| 9.7 断点恢复 | 计划落库、终态幂等 | 验收测试与文档 |
| 9.8 计划卡片 UI | 已有步骤/确认/取消/重试 | 显示「需确认」标记 |
| 9.9 端到端 | 已有基础多步联调 | 审批场景联调 |
| 9.10 质量评测 | 无 | 评测集 + 像素指标 |

## 计划与审批契约

步骤在 `agent_runs.plan` 中的字段：

```json
{
  "id": "s1",
  "tool": "replace_background",
  "params": {"prompt": "海滩"},
  "depends_on": [],
  "run_id": null,
  "status": "waiting",
  "approved": false
}
```

- `status`：`pending / waiting / queued / running / succeeded / failed / canceled`。
- `needsApproval` 的步骤初始为 `waiting`、`approved=false`；确认计划时改为 `pending`、`approved=true`。
- 含任一 `waiting` 步骤的计划不执行；即使只有一步，也返回 `queued` 等用户确认。
- 不含审批步骤的单步计划维持现状：立即执行。
- `PlanStepOut` 增加 `needs_approval` 布尔字段，前端据此显示「需确认」标记（复用 `waiting` 文案）。

## 计划校验

`AgentPlan.findProblem(steps, registry)` 在装配后、执行前检查：

1. 步骤数不超过 `MAX_STEPS`（8）；
2. `id` 非空且唯一；
3. `tool` 已注册；
4. `params` 通过 `ToolParamValidator`（与执行入口同一份 schema）；
5. `depends_on` 只引用存在的步骤，不能依赖自己；
6. Kahn 算法检测环。

发现问题时整份计划不执行：出错步骤标记 `failed`，未开始的步骤保持 `pending`；整轮标记 `failed` 并返回中文错误，用户可重试。

## 取消语义

- `cancelRemaining` 把 `pending/waiting` 置为 `canceled`；
- 对已提交的 `queued/running` 步骤，若 `run_id` 存在则调用 `ToolRunService.cancel`，撤销排队任务；
- 已经终态的 run 跳过，不因取消失败影响整轮状态。

## 质量评测

`AgentQualityTest`（Mock，无需外部服务）：

- 指令集：拆层、换背景、局部消除、多步组合、歧义/不支持指令；
- 断言：工具序列、参数通过 schema、装配后无校验问题；
- 像素指标（测试工具类）：alpha IoU、MAE、PSNR、contain，用 `SplitPixels` 与纯 Java2D 输入验证；
- 评测不请求外部模型，可直接进 CI。

## 里程碑

## M9.1 计划校验 ✅

- [x] `AgentPlan.findProblem`：步数、id、工具、参数、依赖、环
- [x] `AgentService.send` 装配后校验，问题计划不执行、整轮 failed
- [x] 测试：未知依赖、环、非法参数、重复 id
- [x] 提交信息：`feat: 计划校验`

## M9.2 工具审批门控 ✅

- [x] 单步 `needsApproval` 返回 `queued` + 步骤 `waiting`
- [x] 多步计划中审批步骤 `waiting`，确认后置 `pending` + `approved`
- [x] `PlanStepOut.needs_approval`，前端显示「待确认」
- [x] 取消时撤销已排队 run
- [x] 测试：单步审批、混合计划、取消排队任务
- [x] 提交信息：`feat: 工具审批门控`

## M9.3 Agent 质量评测 ✅

- [x] 评测集：工具序列 + 参数 schema 校验
- [x] 像素指标：alpha IoU、MAE、PSNR、contain
- [x] 提交信息：`test: Agent 质量评测`

## M9.4 断点恢复与验收 ✅

- [x] 重复 `continuePlan` 幂等测试
- [x] 浏览器联调：单步审批、多步审批、取消
- [x] README 与验收记录
- [x] 提交信息：`docs: 第九章验收记录`

## 验收记录（2026-11-26，真实 GLM 规划 + 真实 Agnes 换背景）

浏览器（`:7301`）连本地后端（`:7302`），新账号上传 640×480 商品图：

- **单步审批**：发送「把背景换成海滩」，计划卡片显示「1. 换背景 · 需确认 · 待确认」与「执行计划 / 取消」，`reply` 为「「换背景」需要确认后再执行，确认后开始。」；确认前 `revision=1`、图片墙只有原图；点确认后进度 32%→完成，`revision=2`、图片墙新增生成图。
- **混合计划**：发送「先调色再换背景」，步骤 1「调色」等待中、步骤 2「换背景」待确认（`needs_approval=true`）；点「取消」后两步均「已取消」，画布未变化。
- **确认后执行**：重发同一指令并点「执行计划」，步骤 1 同步调色成功，步骤 2 异步换背景完成后回调续跑，两步均「已完成」。
- **断点恢复**：`ignoresRepeatedContinueCallback` 对同一 run 连续回调两次，计划只推进一次，`revision` 保持 3；`duplicateQueueDeliveryDoesNotRepeatEdit` 同一 run 入队两次，只产生一次编辑（`revision=2`、历史 2 条含基线）。
- **计划校验**：`AgentPlanValidationTest` 覆盖超长、重复 id、未知工具、非法参数、缺失依赖、自依赖、环；集成测试断言坏计划不会先执行前面的步骤。

## 风险与约定

- **审批粒度**：确认计划即批准其中所有 `needsApproval` 步骤；不做逐步骤二次弹窗，避免计划卡片交互过重。
- **取消运行中任务**：run 标记 `canceled` 后，正在执行的 handler 写回会失败并被忽略；已产生的素材可能留在图片墙，属于可接受副作用。
- **评测像素指标**：Mock 图是合成图，指标主要用于回归而非主观画质；真实模型效果靠人工验收。
