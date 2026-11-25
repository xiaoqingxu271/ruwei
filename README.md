# AI 修图智能体（Java 版）

Spring Boot 4.1.3 + Java 21 + MySQL 8.0。按 `docs/java-springboot-tutorial.md` 的章节顺序实现。

当前完成：**项目初始化 + 用户认证**（教程第 2 章）。

## 环境

- JDK 21
- Maven（用仓库自带的 `mvnw` 即可）
- Node 20+（本机 Node 26）
- MySQL 8.0

## 首次启动

### 1. 初始化数据库

需要 MySQL root 权限，只需执行一次：

```bash
"D:/Software/MySQL/MySQL Server 8.0/bin/mysql.exe" -u root -p < docs/sql/init.sql
```

脚本会创建 `retouch`、`retouch_test` 两个库和 `retouch / retouch_dev` 账号，不删除任何已有数据。

### 2. 启动后端

```bash
./mvnw spring-boot:run
```

- API：http://localhost:7302
- Swagger：http://localhost:7302/api/docs
- 健康检查：http://localhost:7302/api/health

首次启动时 Flyway 会自动执行 `src/main/resources/db/migration/` 下的迁移。

### 3. 启动前端

```bash
cd frontend
npm ci
npm run dev
```

访问 http://127.0.0.1:7301 ，Vite 会把 `/api` 和 `/events` 代理到后端 7302。

## 用户认证接口

| 方法 | 路径 | 说明 | 成功状态 |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | 注册并写入会话 Cookie | 201 |
| POST | `/api/auth/login` | 登录并写入会话 Cookie | 200 |
| POST | `/api/auth/logout` | 清除会话 Cookie | 204 |
| GET | `/api/auth/me` | 当前用户 | 200 / 401 |

- 请求体：`{"username":"...","password":"..."}`
- 响应体：`{"id":"...","username":"..."}`
- 错误体：`{"detail":"中文提示"}`
- 会话：JWT 放在 HttpOnly Cookie `session` 中，`SameSite=Lax`，开发环境不启用 `Secure`

## 测试

```bash
./mvnw test
```

集成测试使用 `retouch_test` 库，需先执行 `docs/sql/init.sql`。

## 配置

- 默认 profile：`dev`，数据源在 `application-dev.yaml`
- 测试 profile：`test`，数据源在 `src/test/resources/application-test.yaml`
- 生产环境通过环境变量覆盖：`DB_USERNAME`、`DB_PASSWORD`、`JWT_SECRET`、`COOKIE_SECURE`、`APP_ENV`

## 当前范围

- [x] Maven 依赖、配置分层、MySQL 数据源
- [x] Flyway `users` 表迁移
- [x] 统一错误响应 `{"detail":"..."}`
- [x] Spring Security + JWT + HttpOnly Cookie
- [x] 注册 / 登录 / 登出 / me
- [x] `/api/health`、Swagger
- [x] 认证集成测试与前端登录联调

后续章节（素材、生成、画布、Agent、工具、选区、拆层、部署）按教程继续。
