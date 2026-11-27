# 待办：编辑工具（教程第 6 章）

> 进度（2026-11-25）：第 5 章已提交 `fbc1893`（Agent 对话、多步计划、真实规划模型验证）。
> 本文档定义第 6 章的范围、接口契约与验收标准；每个里程碑单独提交。

## 目标

把「同步改文档」和「异步改像素」两类工具收进同一套注册表与执行外壳：

- 工具栏、Agent 共用 `ToolRegistry` 的元数据与参数 schema；
- 同步工具立即返回，异步工具入 Redis Streams，完成后写回会话；
- 工具失败时 UI 拿到中文原因，画布与会话不被半成品污染；
- 单图会话自动采用结果，多图层只改指定层或只进图片墙。

**验收**：工具栏能调用 9 个画布工具并立即生效；调色、去背景、换背景、扩图、超分走队列并写回会话；Agent 能调用调色、去背景、换背景；失败时 UI 显示中文原因且画布不变。

## 不在本章范围

- 选区与 `mask_asset_id`（第 7 章）
- `split_layers` / `promote_object_to_layer`（第 8 章）
- ~~U2Net ONNX 推理~~：已补做（见 M6.4），本章其余范围不变
- 工具审批流：`needs_approval` 只作为元数据返回，拦截逻辑留给第 9 章

## 接口契约

```text
GET  /api/tools                                      → Tool[]

POST /api/sessions/{id}/tools          {tool, params}
     ├─ 同步工具 → 200 ToolInvoke{run, session}
     └─ 异步工具 → 202 ToolInvoke{run: queued, session: 当前状态}
```

```text
Tool = {name, label, description, schema, queued, session_required, needs_approval}
ToolInvoke = {run: Run, session: SessionDetail}
```

`Run` 与第 3 章一致；异步任务完成后前端通过 `/events/runs/{id}` 收到终态，再刷新会话详情。

各工具参数（与前端现有调用一致）：

| 工具 | 入参 | 队列 | 写回 |
| --- | --- | --- | --- |
| `adjust_image` | `layer_id?` + 11 个 -1..1 调色参数（`vignette` 0..1） | 是 | 替换目标图层，单图采用 |
| `remove_background` | `layer_id?` | 是 | 替换目标图层，`subject` 素材 |
| `replace_background` | `prompt` 必填、`count` 1..4、`negative_prompt?` | 是 | 单图写背景层并采用；多图/已拆层只进图片墙 |
| `expand_canvas` | `ratio` 必填、`prompt?` | 是 | 单图采用；已拆层只进图片墙 |
| `upscale_image` | `scale` 2..4 | 是 | 单图采用；已拆层只进图片墙 |

## 关键决策

1. **`ToolSpec` 是唯一事实来源**
   - 增加 `queued / sessionRequired / needsApproval`，schema 同时供规划模型、服务端校验和 `GET /api/tools` 使用。
   - 已注册工具才可被 Agent 规划；新增工具只需登记，前端工具栏按元数据渲染。
2. **参数校验手写，不引入 JSON Schema 库**
   - 当前 schema 只用到 object/string/number/boolean/enum/min/max，手写校验足够，报错可控为中文。
   - 先校验再建 `tool_runs`：参数错误直接 422，不留下失败任务。
3. **执行外壳统一写回**
   - `ToolRunExecutor`：start → handler → 会话写回 → succeed/fail → 计划续跑。
   - `session_id` 为空（创作页直接生成）时跳过写回。
   - 写回是独立事务：文档、当前图、图片墙、`edit_history`、`revision` 一次提交。
4. **Agent 计划按任务完成事件续跑**
   - 异步步骤提交后计划停在 `running`，步骤写 `run_id`；
   - 任务终态后 `AgentService.continuePlan(runId)` 回填步骤状态并继续后续步骤。
5. **去背景先做边缘连通兜底**
   - 从图像边缘做连通生长：相邻颜色容差 + 边缘样本色域双重约束，能处理渐变与多色背景；
   - 移除面积异常大时退回四角键色，避免顺着低对比柔边吃进主体；
   - 当时未引入 ONNX：模型分发方式未定。后续 M6.4 已接入 U2Net，边缘连通保留为模型缺失/推理失败时的降级路径。
6. **结果写回规则**
   - `writeLayerImage`：多层只改指定层、不拍平、不切当前图；单图同步 `adopt_asset_id`。
   - 只进图片墙的结果仍写 `edit_history` 并递增 `revision`，用户能在编辑记录里找到这次生成。

---

## M6.1 执行外壳、写回与工具元数据 ✅

- [x] `ToolSpec` 增加 `queued/sessionRequired/needsApproval`，保留旧构造签名
- [x] `ToolParamValidator`：必填、类型、枚举、范围；中文报错 `tool/ToolParamException`
- [x] `SessionToolService.invoke` 统一走注册表：校验 → 同步执行或入队
- [x] `ToolRunExecutor` 在成功前调用 `SessionRunRecorder` 写回，终态后继续 Agent 计划
- [x] `SessionService.applyRunResult`：文档 / 当前图 / 图片墙 / 历史 / revision
- [x] `AgentService.continuePlan`：任务终态回填步骤并继续计划
- [x] `GET /api/tools` 元数据接口
- [x] 测试：`ToolParamValidatorTest`、`ToolControllerTest`、`SessionWritebackTest`、Agent 续跑
- [x] 提交信息：`feat: 工具执行外壳与元数据`

## M6.2 像素工具：调色与去背景 ✅

- [x] `pixels/ImagePixels`：11 参调色、边缘连通抠图（四角兜底）、PNG 编码，保留 alpha
- [x] `AdjustImageHandler`：读目标层 → 调色 → 新素材 → 写回图层
- [x] `RemoveBackgroundHandler`：读目标层 → 边缘连通抠图 → `subject` 素材 → 写回
- [x] 注册 `adjust_image / remove_background` 元数据与 MockPlanner 关键词
- [x] 测试：`ImagePixelsTest`、`PixelToolTest`（入队/写回/采用/参数 422）、Agent 调色续跑
- [x] 提交信息：`feat: 调色与去背景工具`

## M6.3 AI 工具：换背景、扩图、超分 ✅

- [x] `SessionFlattener`：按文档顺序拍平为白底 PNG
- [x] `ReplaceBackgroundHandler`：单图写背景层，多图/已拆层只进图片墙
- [x] `ExpandCanvasHandler`：`Ratios.coverSize` + 改画幅生成，单图采用
- [x] `upscale_image` 会话分支：拍平 → 放大 → 单图采用
- [x] 注册三项元数据与 MockPlanner 关键词
- [x] Agent 先写 `run_id` 再入队，避免 worker 先完成导致续跑找不到步骤
- [x] 测试：`AiToolTest`（单图/多图/多层/扩图/超分）、Agent 多步确认后连续续跑
- [x] 前端联调与 README 更新
- [x] 提交信息：`feat: AI 换背景、扩图与超分工具`

## M6.4 U2Net ONNX 抠图 ✅

- [x] 引入 ONNX Runtime 1.20.0（1.31.x 在 Windows + JDK 21 上创建环境即崩溃）
- [x] `models/u2netp.onnx`（4.4 MB，Apache-2.0）与来源/哈希说明
- [x] 完整版 `models/u2net.onnx`（176 MB）不入库，`auto` 优先使用，缺失时退回轻量版
- [x] `MattingProperties`：`provider` / `model-path` / `fallback-model-path` / `threads`
- [x] `U2NetMatte`：320×320 预处理、单通道显著图、双线性放大、与原 alpha 相乘
- [x] `MattingService`：`auto` 懒加载、`corner` 强制降级、模型缺失/加载/推理失败自动回退
- [x] `remove_background` 与 `split_layers` 改用 `MattingService`
- [x] 测试：`U2NetMatteTest`（几何/归一化/真实推理）、`MattingServiceTest`（降级）
- [x] README、CLAUDE.md 与拆层待办同步更新

## 风险与约定

- **像素实现先求正确**：Java2D/逐像素循环，2048×2048 内可接受；不做 GPU 与流式处理。
- **队列幂等**：写回放在 `runs.succeed` 前；重复投递因 `status.isTerminal()` 直接跳过，不会二次写回。
- **失败语义**：参数错误不建任务；执行失败保留 `tool_runs.error`，会话与画布不变。
- **测试不请求外部模型**：test profile 强制 `image.provider=mock`、`agent.provider=mock`。
