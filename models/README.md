# 本地模型

## u2netp.onnx

- 用途：`remove_background` 与 `split_layers` 的 U2Net 抠图推理（输入 320×320，输出单通道显著图）。
- 来源：Hugging Face 镜像 `Heliosoph/u2net-onnx`（原始模型为 xuebinqin/U-2-Net 的 u2netp），
  `LICENSE-u2net.md` 随模型保留。
- 大小 / SHA-256：4,574,861 字节 / `309c8469258dda742793dce0ebea8e6dd393174f89934733ecc8b14c76f4ddd8`。
- 配置：`app.matting.model-path`（默认 `models/u2netp.onnx`）；`app.matting.provider=corner`
  可强制走本地边缘连通抠图，`auto` 在模型缺失时自动降级。
- 替换为完整版 `u2net.onnx`（约 176MB，精度更高）只需改 `model-path`，推理代码不变。
- 注意：ONNX Runtime 固定为 1.20.0。实测 1.31.1 在 Windows + JDK 21（JDK `bin` 自带
  `msvcp140.dll` 14.31）上创建 OrtEnvironment 时 JVM 直接崩溃；1.20.0 验证可用。
  升级 ONNX Runtime 前先在本机跑一次 `U2NetMatteTest` 的真实推理用例。
