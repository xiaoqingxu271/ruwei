# 本地模型

`remove_background` 与 `split_layers` 共用 U2Net 抠图（输入 320×320，输出单通道显著图）。
许可证见同目录 `LICENSE-u2net.md`（Apache-2.0）。

## 模型选择

`app.matting.provider=auto`（默认）按顺序尝试：

1. `app.matting.model-path`，默认 `models/u2net.onnx`（完整版，精度更高）
2. `app.matting.fallback-model-path`，默认 `models/u2netp.onnx`（轻量版，随仓库提供）
3. 本地边缘连通抠图（`ImagePixels.removeBackground`）

任一模型缺失或加载失败会自动尝试下一个；`provider=corner` 直接跳到第 3 步。

## u2net.onnx（完整版，不随仓库提交）

- 大小 / SHA-256：175,997,641 字节 / `8d10d2f3bb75ae3b6d527c77944fc5e7dcd94b29809d47a739a7a728a912b491`
- 体积超过 Git 托管限制，已加入 `.gitignore`，需要时自行下载：

```bash
curl -L -o models/u2net.onnx \
  https://hf-mirror.com/Heliosoph/u2net-onnx/resolve/main/u2net.onnx
```

- 来源：Hugging Face 镜像 `Heliosoph/u2net-onnx`（原始模型为 xuebinqin/U-2-Net 的 u2net）。
- 下载后无需改配置，`auto` 会优先使用它；也可用 `U2NET_MODEL` 指向其他路径。

## u2netp.onnx（轻量版，随仓库提供）

- 大小 / SHA-256：4,574,861 字节 / `309c8469258dda742793dce0ebea8e6dd393174f89934733ecc8b14c76f4ddd8`
- 来源同上（xuebinqin/U-2-Net 的 u2netp），保证全新克隆无需下载模型也能抠图。

## 注意

- ONNX Runtime 固定为 1.20.0。实测 1.31.1 在 Windows + JDK 21（JDK `bin` 自带
  `msvcp140.dll` 14.31）上创建 OrtEnvironment 时 JVM 直接崩溃；1.20.0 验证可用。
  升级 ONNX Runtime 前先在本机跑一次 `U2NetMatteTest` 的真实推理用例。
- 模型只在首次抠图时加载；完整版加载更慢、占用内存更多，换来更干净的边缘和阴影区域。
  本机实测 320×320 推理约 0.6 秒/张，轻量版约 0.25 秒/张。
