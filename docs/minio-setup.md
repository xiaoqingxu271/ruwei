# 本机 MinIO 启动说明

第 3 章起，图片文件存对象存储，数据库只保存 `storage_key` 等元数据。
本地开发使用 MinIO（S3 兼容），业务代码只依赖 `StorageService` 接口。

## 文件位置

| 内容 | 路径 |
| --- | --- |
| MinIO 服务端 | `D:\Software\minio\minio.exe` |
| MinIO 客户端 | `D:\Software\minio\mc.exe` |
| 数据目录 | `D:\Software\minio\data` |
| 日志 | `D:\Software\minio\minio.log` |

## 下载

官方 `https://dl.min.io/...` 直链已返回 410，使用国内镜像：

```bash
curl -L -o minio.exe https://dl.minio.org.cn/server/minio/release/windows-amd64/minio.exe
curl -L -o mc.exe https://dl.minio.org.cn/client/mc/release/windows-amd64/mc.exe
```

## 启动

Git Bash：

```bash
cd "D:/Software/minio"
MINIO_ROOT_USER=retouch MINIO_ROOT_PASSWORD=retouch_dev \
  ./minio.exe server "D:/Software/minio/data" \
  --address ":7313" --console-address ":7314"
```

或在 cmd 中：

```bat
cd /d D:\Software\minio
set MINIO_ROOT_USER=retouch
set MINIO_ROOT_PASSWORD=retouch_dev
minio.exe server D:\Software\minio\data --address ":7313" --console-address ":7314"
```

- S3 API：http://127.0.0.1:7313
- 管理控制台：http://127.0.0.1:7314
- 账号 / 密码：`retouch` / `retouch_dev`

## 桶

后端启动时 `MinioStorageService` 会自动创建桶 `retouch`。
也可以手动创建：

```bash
cd "D:/Software/minio"
./mc.exe alias set local http://127.0.0.1:7313 retouch retouch_dev
./mc.exe mb --ignore-existing local/retouch
./mc.exe ls local
```

## 应用配置

配置在 `src/main/resources/application.yaml` 的 `app.s3` 下，可用环境变量覆盖：

| 环境变量 | 默认值 |
| --- | --- |
| `S3_ENDPOINT` | `http://127.0.0.1:7313` |
| `S3_PUBLIC_ENDPOINT` | `http://127.0.0.1:7313` |
| `S3_ACCESS_KEY` | `retouch` |
| `S3_SECRET_KEY` | `retouch_dev` |
| `S3_BUCKET` | `retouch` |
| `S3_URL_TTL` | `900`（秒） |

`/api/health` 会返回 `storage` 字段；MinIO 未启动时显示 `error: ...`，但应用仍可启动。
