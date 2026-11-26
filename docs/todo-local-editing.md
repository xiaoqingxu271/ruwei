# 待办：区域选择和局部编辑（教程第 7 章）

> 进度（2026-11-26）：第 7 章已完成并验收，提交 `c9e18a2`（选区接口与点选笔刷）、`488e16f`（局部消除与替换）、`3da5afd`（选区接入 Agent）。
> 本文档定义第 7 章的范围、接口契约与验收标准；每个里程碑单独提交。

## 目标

让「点一下 / 涂一笔」得到的选区贯穿后端与前端，并且只改选区内：

- 选区落在 Redis，带 revision 与 24 小时 TTL，画布一变即失效；
- 点选与笔刷都能生成透明遮罩，前端覆盖层直接使用；
- 局部消除、局部替换只改选中区域，选区外像素不变；
- 选区可以钉进 Agent 多步计划，后续步骤共用同一张遮罩。

**验收**：完成教程 7.9 的四个用例——点选人物 → 消除 → 背景自然；点选衣服 → 替换成红色 → 选区外不变；涂抹选区跨两层 → 只改最上层；画幅变化后旧选区返回 409。SAM 不可用时圆圈兜底仍能走通全流程。

## 不在本章范围

- SAM / ONNX 推理：与 U2Net 一样，等模型文件与分发方式确定后单独接入；本章用「魔法棒 + 圆圈」兜底
- `promote_object_to_layer`（成层）：按教程属于第 8 章；前端按钮已预留，后端暂不注册
- 拆层与 OCR（第 8 章）
- 工具审批流（第 9 章）

## 接口契约

```text
POST   /api/sessions/{id}/selection/prepare            → 204
POST   /api/sessions/{id}/selection   {revision, points?, strokes?, radius?, append?}
                                                       → 200 Selection / 409 / 422
GET    /api/sessions/{id}/selection                     → 200 Selection / 204
DELETE /api/sessions/{id}/selection                     → 204
```

```text
Selection = {
  revision: int,
  mask: Asset,                       // kind=mask，透明 PNG，选中处半透明着色
  markers: [{index, x, y}]           // 归一化坐标，仅点选产生
}
```

- `points` 与 `strokes` 二选一；坐标均为 0–1 归一化值。
- `append=true` 时与当前 revision 的选区并集；`radius` 为笔刷宽度占短边比例，默认 `0.03`。
- 参数错误 422 且中文；revision 与当前画布不一致 409「画布已更新，请重新选择」。
- `prepare` 当前为空操作（无 SAM embedding），保留给前端预热调用，保证换模型时接口不变。

## 工具

| 工具 | 入参 | 队列 | 写回 |
| --- | --- | --- | --- |
| `erase_region` | `mask_asset_id?`、`revision?`、`layer_id?`、`prompt?` | 是 | 替换目标图层，单图采用 |
| `replace_region` | 同上，`prompt` 必填 | 是 | 替换目标图层，单图采用 |

- 有选区：只把模型结果合成进遮罩内，选区外保持原字节；遮罩外扩 3 px 后再羽化，避免边缘残影。
- 无选区：改目标图层整层（按透明通道合成）；`layer_id` 缺省取最上层可见图像。
- 有选区且未点名图层：取选区覆盖的最上层可见图像层；遮罩与该层无交集时报「选区没有覆盖到该图层」。
- 成功执行后清除 Redis 选区；revision 随即递增，旧遮罩不能再次使用。

## 关键决策

1. **选区存 Redis，不建表**
   - key `selection:{sessionId}`，value `{revision, mask_asset_id, markers}`，TTL 24 小时。
   - revision 不匹配视为无选区；遮罩素材尺寸与当前画布不一致同样判失效。
2. **遮罩先存 Asset，再引用 id**
   - 遮罩 PNG 走现有 `AssetService`（`kind=mask`），不进会话图片墙；Redis 只存 id，避免大 JSON。
   - 遮罩内容为选中处 `(95,152,173,255)`、其余透明；编辑时取 alpha 通道作为灰度遮罩。
3. **点选先做魔法棒 + 圆圈兜底**
   - 从点击点做颜色容差泛洪；区域过小（噪声/渐变）时画半径 16% 短边的圆，保证总能选中。
   - 无需新依赖，也无需模型文件；接入 SAM 后只替换选点实现。
4. **笔刷闭合成面**
   - 3 个点以上先填多边形，再描圆头轮廓带；单点画圆点；与已有选区取并集。
   - 宽度 = `max(2, 短边 × radius)`，与前端预览使用同一比例。
5. **只合成遮罩内**
   - 模型返回整图后缩放回图层尺寸，按羽化后的遮罩逐像素混合；选区外保持原图字节。
   - 局部消除先把遮罩外扩 3 px，再羽化 1–2 px；局部替换只羽化。
6. **选区钉入计划**
   - 一轮计划在 `send` 时读取当前选区，把 `mask_asset_id` 写进所有带该参数的工具步骤。
   - 执行时显式 id 优先，不校验 revision；只校验遮罩尺寸与当前画布一致，因此第一步改画布后仍能续跑。
7. **不新增 Maven 依赖**
   - 遮罩栅格化、泛洪、外扩、羽化、合成均用 Java2D / 逐像素循环；图像模型只负责修背景。

---

## M7.1 选区存储与接口 ✅

- [x] `SelectionStore`：Redis 读写、24h TTL、revision 校验
- [x] `POST/GET/DELETE /selection` 与 `prepare`（204）
- [x] 点选 / 笔刷入参校验：空选区 422、坐标越界 422、修订号过期 409
- [x] `SelectionOut` 复用 `AssetOut`，返回签名 URL
- [x] 测试：`SelectionApiTest`（保存/取回/追加/清除/过期/无选区）
- [x] 提交信息：`feat: 选区接口与点选笔刷`

## M7.2 点选与笔刷遮罩 ✅

- [x] `MaskOps`：魔法棒、圆圈兜底、多边形填充、轮廓带、并集
- [x] 遮罩可视化 PNG + alpha 读取
- [x] `canvasMask` 转 `layerMask`（按图层位置裁切、空交集报错）
- [x] 羽化、外扩、`applyMasked`（选区外不变）
- [x] 测试：`MaskOpsTest`（形状、并集、裁切、合成、外扩）
- [x] 与 M7.1 同一次提交：`feat: 选区接口与点选笔刷`

## M7.3 局部消除与替换 ✅

- [x] 注册 `erase_region` / `replace_region` 元数据（遮罩与 revision 对模型隐藏）
- [x] `EraseRegionHandler`：外扩 → 模型修复 → 只合成遮罩内
- [x] `ReplaceRegionHandler`：提示词模板 → 羽化合成
- [x] 图层 × 选区目标解析：点名图层 / 选区覆盖的最上层 / 空交集报错
- [x] 成功后清除选区
- [x] 测试：`RegionToolTest`（消除/替换/跨层/过期/空交集/选区外不变）
- [x] 提交信息：`feat: 局部消除与替换工具`

## M7.4 Agent 接入与前端联调

- [x] `MockPlanner` 支持「消除选中」「替换成…」关键词
- [x] `AgentService.send` 把当前选区钉进需要遮罩的步骤
- [x] 测试：多步计划共用同一 mask、续跑不丢选区（`AgentConversationTest`）
- [x] 前端点选/笔刷、清除、消除、替换浏览器联调（前后端字段已对齐：`mask_asset_id` / `revision` / `layer_id`）
- [x] README 选区接口、局部工具与 Agent 钉选区说明
- [x] 提交信息：`feat: 选区接入 Agent 多步计划`

## 验收记录（2026-11-26，真实 Agnes + 真实 GLM）

- **点选 → 消除**：点选红色杯子得到遮罩 bbox `(180,280)–(391,460)`（主体 + 把手），revision 1→2；消除后仅遮罩外扩 3 px + 羽化 1 px 的过渡带内像素有变化，过渡带外 0 像素改变。
- **点选 → 替换**：点选蓝色书本得到 bbox `(470,350)–(661,471)`，revision 2→3；选区内均值 `(45,90,170)` → `(47,182,13)`，选区外 1 px 之外 0 像素改变。
- **笔刷 → 清除**：三段涂抹生成的遮罩 bbox 与笔迹一致，无点选标记；清除后 `GET /selection` 返回 204，工具按钮重新禁用。
- **旧修订号**：revision 3 时点选，水平翻转使画布到 revision 4，再用 revision 3 提交选区返回 409「画布已更新，请重新选择」。
- **Agent 钉选区**：选区 +「先调色再消除选中的书本」由 GLM 规划为两步；调色 revision 4→5，消除 5→6 且 `edit_history.params.mask_asset_id` 与发送时选区一致，两步均成功，结束后选区清空。
- **跨层目标**：单层会话无法在浏览器复现；由 `RegionToolTest.targetsTopmostLayerUnderMask` 覆盖（涂抹同时覆盖两层时只改最上层）。

## 风险与约定

- **点选精度**：魔法棒对纯色/近似色物体有效，复杂照片会退化为局部色块或圆圈；这是 SAM 缺位时的已知限制。
- **变换图层**：遮罩裁切按 `transform.x/y` 与图层宽高计算，旋转/斜切图层暂按包围盒近似。
- **性能**：遮罩与合成都是整图循环，2048×2048 内可接受；泛洪使用显式栈，避免递归爆栈。
- **测试不请求外部模型**：test profile 强制 `image.provider=mock`、`agent.provider=mock`。
