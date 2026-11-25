# 待办：项目初始化 + 用户模块（教程第 2 章）

> 进度（2026-11-25）：P1–P8 已完成并验证（后端 20 个测试通过，浏览器完成注册/刷新/登出/登录），已提交 `12df90b`。
>
> 第 3 章（对象存储、生成与推送）已完成 3.1–3.5、3.7–3.10：`StorageService` + MinIO、`ImageProbe`、`assets` 表、上传/列表/详情/素材库接口；`ImageProvider` 接口 + Mock 占位图；画幅比例与尺寸体系；`tool_runs` 表与单向状态机；Redis Streams 队列与 Worker；`POST /api/generations`、`POST /api/edits`、`POST /api/upscales`、`GET /api/runs/{id}`、`GET /events/runs/{id}` SSE；前端创作页四宫格与进度条已联调。3.6 未接 DashScope，改用 Agnes（OpenAI 风格）图像接口 `agnes-image-2.5-flash` 完成真实生成，`IMAGE_PROVIDER=agnes` + `AGNES_API_KEY` 启用；Mock 仍为默认，测试固定走 Mock。
>
> 目标：工程能启动、数据库能迁移、注册/登录/登出/me 可用、Cookie 会话与前端登录页跑通。
> 依据：`docs/java-springboot-tutorial.md` 与 `D:\Code\ai-picture-editor` 的 Python 实现。

---

## 0. 已确认的决策

| 项 | 决定 | 影响 |
| --- | --- | --- |
| Spring Boot | **保持 4.1.3**（不改骨架） | Security 7 / Jackson 3 写法，教程示例需微调 |
| 数据库 | **本机 MySQL 8.0.45**（已在 3306 运行） | 不用 compose；UUID 用 `char(36)`、时间用 `datetime(6)` UTC、JSON 用 `json` |
| 本次范围 | **教程第 2 章全量 + 前端联调** | 含 Swagger、健康检查、认证单测、复制 frontend |
| Redis / MinIO | 本机无 Docker，且本阶段用不到，**本次不引入依赖、不写探针**；健康检查只查数据库 | 第 3 章需要时再按需添加 |

**已替你做的两个小决定**（可随时推翻）：
1. 本阶段 Flyway **只建 `users` 表**；其余 6 张表随各自章节用 V2、V3… 增加，避免提前固化错误结构。
2. 后端端口从 8080 改为 **7302**，与前端 Vite 代理和原项目保持一致。

---

## 1. 当前基线（2026-11-25）

**已有**
- `pom.xml`：Spring Boot 4.1.3、Java 21、`spring-boot-starter-webmvc`、devtools、`webmvc-test`
- `AiPhotoEditingApplication`、`application.yaml`（端口 8080）、`contextLoads` 测试

**缺失**
- 依赖：Validation / Security / Data JPA / Data Redis / Actuator / Flyway / PostgreSQL 驱动 / JJWT / springdoc / MinIO
- 目录：`common` `config` `security` `auth` `health`
- 数据库：本机 MySQL 8.0.45 已运行，但无迁移脚本、无 `users` 表
- 前端：本仓库无 `frontend/`
- 本机：有 JDK 21、Node 26、MySQL 8.0.45；**无 Docker、无 WSL 发行版**

---

## 2. 现在立刻要做的两件事

### 2.1 准备 MySQL 库（需要你操作）
MySQL 已安装在 `D:\Software\MySQL\MySQL Server 8.0`，服务名 `MySQL80`，端口 3306。

用 root 登录（路径按实际安装位置）：
```bash
"D:/Software/MySQL/MySQL Server 8.0/bin/mysql.exe" -u root -p
```
执行：
```sql
CREATE DATABASE retouch CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE retouch_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'retouch'@'localhost' IDENTIFIED BY 'retouch_dev';
GRANT ALL PRIVILEGES ON retouch.* TO 'retouch'@'localhost';
GRANT ALL PRIVILEGES ON retouch_test.* TO 'retouch'@'localhost';
FLUSH PRIVILEGES;
```
验证：
```bash
"D:/Software/MySQL/MySQL Server 8.0/bin/mysql.exe" -u retouch -pretouch_dev retouch -e "select 1;"
```
> 如果 Connector/J 连接时报 `Access denied`，把 `'retouch'@'localhost'` 换成 `'retouch'@'%'`。MySQL 8 默认 `caching_sha2_password`，Connector/J 8 可以直接连。

### 2.2 我并行开始代码改造（不依赖数据库）
- 改 `pom.xml`、端口与配置
- 建包结构与 DTO / 异常骨架
- 写 `User` 实体、Flyway 脚本、Security/JWT/认证接口
- 数据库就绪后跑迁移与集成测试

---

## 3. 待办清单

### P1 工程与依赖（半天）
- [ ] `pom.xml` 只加**本阶段真正用到**的依赖（遵循 `CLAUDE.md` 的按需引入规范）：
  - [ ] `spring-boot-starter-validation`：DTO 校验
  - [ ] `spring-boot-starter-security`：过滤器链、BCrypt
  - [ ] `spring-boot-starter-data-jpa`：`users` 表读写
  - [ ] `com.mysql:mysql-connector-j`（runtime）：MySQL 驱动
  - [ ] `spring-boot-starter-flyway` + `flyway-mysql`：建表迁移（Boot 4 的 Flyway 自动配置在这个 starter 里）
  - [ ] `io.jsonwebtoken:jjwt-api` / `jjwt-impl` / `jjwt-jackson`：会话令牌
  - [ ] `org.springdoc:springdoc-openapi-starter-webmvc-ui`：本阶段 Swagger 验收需要
  - [ ] 测试：`spring-security-test`
  - [ ] **暂不引入**：Data Redis、Actuator、MinIO、ONNX、OpenCV（等到对应章节）
- [ ] 建包：`common` `config` `security` `auth` `health`
- [ ] `application.yaml`：端口 7302、MySQL 数据源、Flyway、JPA validate、虚拟线程、Jackson SNAKE_CASE
  - JDBC URL 带 `connectionTimeZone=UTC`
  - JPA 属性：`hibernate.jdbc.time_zone=UTC`、`hibernate.type.preferred_uuid_jdbc_type=CHAR`
- [ ] 新增 `application-dev.yaml`（本地库账号）与 `application-test.yaml`（`retouch_test`）
- [ ] `.gitignore` 增加 `.env`、`frontend/node_modules/`
- [ ] `mvnw -q compile` 通过

### P2 数据层（半天）
- [ ] `src/main/resources/db/migration/V1__users.sql`（MySQL 方言）
  - `id char(36) not null primary key`
  - `username varchar(32) collate utf8mb4_bin not null` + 唯一索引（保持大小写敏感）
  - `password_hash varchar(128) not null`
  - `created_at datetime(6) not null default current_timestamp(6)`
  - 表选项 `engine=InnoDB default charset=utf8mb4`
- [ ] `auth/User.java`：`@Entity @Table(name="users")`，`@UuidGenerator`，`created_at` 用 `Instant`，字段与表一致
  - 依赖 `hibernate.type.preferred_uuid_jdbc_type=CHAR`，让 UUID 映射到 `char(36)` 而不是 `binary(16)`
- [ ] `auth/UserRepository.java`：`Optional<User> findByUsername(String)`、`boolean existsByUsername(String)`
- [ ] 启动应用确认 Flyway 自动建表、JPA `validate` 通过

### P3 公共层（半天）
- [ ] `common/ApiException`（带状态码与中文 message）
- [ ] `common/GlobalExceptionHandler`：
  - [ ] 业务异常 → `{"detail":"..."}`
  - [ ] `MethodArgumentNotValidException` → 422，取第一条中文校验消息
  - [ ] 兜底 500，日志带路径
- [ ] `auth/dto/Credentials.java`（record，构造时 `strip()` username）
  - `username`：3–32 位 `\p{L}\p{N}_`，中文提示「用户名只能包含字母、数字和下划线」
  - `password`：6–64 位
- [ ] `auth/dto/UserOut.java`（id、username）

### P4 安全与认证（1 天）
- [ ] `config/AppProperties`（`app.jwt.*`、`app.cookie.*`、`app.env`）
- [ ] `security/JwtService`：HS256 签发/解析，`sub=userId`，TTL 24h，密钥 ≥32 字节
- [ ] `security/AuthCookie`：名 `session`、`HttpOnly`、`SameSite=Lax`、`Path=/`、`Max-Age=86400`、生产 `Secure`
- [ ] `security/JwtCookieFilter`：读 Cookie → 解析 → 查用户 → 写入 SecurityContext；无效则放行为匿名
- [ ] `config/SecurityConfig`：
  - stateless、关闭 CSRF（与原项目一致）
  - 放行 `POST /api/auth/register|login|logout`、`GET /api/health`、Swagger
  - 其余 `authenticated()`
  - 401 返回 `{"detail":"未登录或会话已过期"}`
  - `BCryptPasswordEncoder`
- [ ] `auth/AuthService`：register（唯一冲突转 `UsernameTaken`）、authenticate、getById
- [ ] `auth/AuthController`：
  - `POST /api/auth/register` → 201 + Set-Cookie + `{id,username}`
  - `POST /api/auth/login` → 200 + Set-Cookie
  - `POST /api/auth/logout` → 204 + 删除 Cookie
  - `GET /api/auth/me` → 200 / 401
- [ ] `security/CurrentUser` 参数解析器（或 `@AuthenticationPrincipal`）
- [ ] 409「该用户名已被占用」；401「用户名或密码错误」；422 校验消息

### P5 健康检查与文档（半天）
- [ ] `health/HealthController`：`GET /api/health` 返回 `{"api":"ok","database":"ok"}`
  - DB 用 `JdbcTemplate` 查 `select 1`，失败返回 `error: ...` 但接口仍 200
  - Redis / MinIO 探针等第 3 章引入对应依赖时再补
- [ ] springdoc：`/api/docs`、`/api/openapi.json`
- [ ] 确认 Security 放行 Swagger 路径

### P6 测试（半天）
- [ ] `JwtServiceTest`：签发→解析、过期/篡改返回空
- [ ] `AuthControllerTest`（`@SpringBootTest` + `MockMvc`，连 `retouch_test`）：
  - [ ] 注册 201 + Cookie + username 正确
  - [ ] 重复注册 409
  - [ ] 登出后 `/me` 401
  - [ ] 登录后 `/me` 200
  - [ ] 错误密码 401
  - [ ] 未登录 `/me` 401
  - [ ] 非法用户名 422
- [ ] `mvnw test` 全绿

### P7 前端联调（半天）
- [ ] 复制 `D:\Code\ai-picture-editor\frontend` → `frontend/`（不含 `node_modules`、`dist`）
- [ ] `cd frontend && npm install`
- [ ] 确认 `vite.config.ts` 代理已指向 `http://localhost:7302`（原文件已正确）
- [ ] 后端 `server.port: 7302`，前端 7301
- [ ] 浏览器验收：注册 → 自动进入 → 刷新仍登录 → 登出 → 登录
  - 注：`/create` 会因素材接口未实现而报错，属第 3 章范围；本阶段只要求认证链路通过

### P8 收尾
- [ ] `mvnw -q compile` + `mvnw test`
- [ ] 用 curl 跑一遍认证契约
- [ ] 更新 README / 记录启动命令
- [ ] git 提交（初始化 + 用户模块各一次，或合并为一次）

---

## 4. 验收标准（Definition of Done）

**后端契约**
```bash
# 注册：201 + Set-Cookie: session=...
curl -i -c cookies.txt -H "Content-Type: application/json" \
  -d '{"username":"alice_01","password":"secret123"}' \
  http://localhost:7302/api/auth/register

# 重复注册：409 {"detail":"该用户名已被占用"}
# 登出：204，之后 /me 返回 401
# 登录错误密码：401 {"detail":"用户名或密码错误"}
# 登录成功：200，/me 返回 {"id":"...","username":"alice_01"}
# 非法用户名：422 {"detail":"用户名只能包含字母、数字和下划线"}
curl -i -b cookies.txt http://localhost:7302/api/auth/me
curl -i http://localhost:7302/api/health
```

**前端**
- `/auth` 注册/登录成功，跳转 `/create`
- 刷新页面后 `useCurrentUser()` 仍返回用户（Cookie 生效）
- 登出后访问受保护路由回到 `/auth`

**工程**
- `mvnw test` 全绿
- 启动日志显示 Flyway 迁移成功、JPA validate 通过
- Swagger `/api/docs` 能看到 4 个 auth 接口

---

## 5. 风险与注意事项

1. **Spring Boot 4 差异**：默认 Jackson 3（包名 `tools.jackson.*`）、Spring Security 7、springdoc 需 3.x。写代码时以实际编译结果为准，不照抄 3.x 示例的 import。
2. **没有 Docker**：不要写 `docker-compose.yml` 期望能跑；本阶段用本机 MySQL。Testcontainers 也不可用，集成测试直连 `retouch_test`。Redis/MinIO 本阶段不引入，等第 3 章再按需添加。
3. **MySQL 方言**：
   - UUID 用 `char(36)`，必须同时设置 `hibernate.type.preferred_uuid_jdbc_type=CHAR`，否则 Hibernate 默认映射 `binary(16)`，`validate` 会失败。
   - 时间统一存 UTC：JDBC URL 带 `connectionTimeZone=UTC`，并设置 `hibernate.jdbc.time_zone=UTC`。
   - `username` 必须用 `utf8mb4_bin`，否则默认 `utf8mb4_0900_ai_ci` 会把 `Alice` 和 `alice` 当成重复用户。
   - `json` 列只做整份读写，不照搬 PG 的 `->>`、`#>` 等 JSON 路径语法；原项目也没有这类查询。
3. **Cookie**：开发环境 `Secure=false`，否则 `http://localhost` 收不到 Cookie；生产必须 `Secure=true`。
4. **唯一冲突**：并发注册靠数据库唯一索引兜底，捕获 `DataIntegrityViolationException` 转 409，不要只做 `existsByUsername` 预查。
5. **BCrypt 长度**：哈希固定 60 字符，`varchar(128)` 足够；不要存明文或自行加盐。
6. **用户名归一化**：先 `strip()` 再校验，否则 `" alice "` 会绕过长度/字符检查。
7. **前端会报错是正常的**：登录后 `/create` 调用的素材/会话接口尚未实现，控制台 404 不代表认证失败。

---

## 6. 建议的第一批动作

1. 你用 root 建好 MySQL 的 `retouch` / `retouch_test` 两个库和 `retouch` 用户。
2. 我同时完成 P1（pom + 配置 + 包结构）并跑通 `mvnw -q compile`。
3. 数据库就绪后做 P2–P4，先用 curl 验证四个认证接口。
4. 最后 P6 测试 + P7 前端联调 + P8 收尾。
