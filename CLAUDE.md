# CLAUDE.md

## 项目

AI 修图智能体的 Java 版，Spring Boot 4.1.3 + Java 21 + MySQL 8.0。
按 `docs/java-springboot-tutorial.md` 的章节顺序实现，原 Python 参考项目位于 `D:\Code\ai-picture-editor`。
待办与当前阶段范围见 `docs/todo-init-and-auth.md`。

## 工程规范

### 依赖按需引入

- **只在实际开发某个模块、真正用到某个库时，才往 `pom.xml` 添加该依赖**；不为后续章节预埋依赖。
- 引入依赖时在当次提交或任务说明中写清用途，例如「JJWT：签发/校验会话令牌」。
- 优先使用 Spring Boot BOM 管理的版本；仅 BOM 未管理的库才显式写 `<version>`。
- 暂时用不到的依赖（如 Redis、MinIO、Actuator、ONNX Runtime、OpenCV）等对应章节开始时再加。

**当前阶段（项目初始化 + 用户模块）允许引入**：Validation、Security、Data JPA、MySQL 驱动、Flyway、JJWT、springdoc（本阶段需要 Swagger 时）、测试相关依赖。

### Spring Boot 4 注意

- Flyway 自动配置由 `spring-boot-starter-flyway` 引入；只加 `flyway-core` 不会自动执行迁移。
- 测试注解 `@AutoConfigureMockMvc` 位于 `org.springframework.boot.webmvc.test.autoconfigure`。
- 默认使用 Jackson 3，包名为 `tools.jackson.*`，不要照抄 Jackson 2 的 `com.fasterxml.jackson.*` 示例。

### 数据库约定（MySQL 8.0）

- UUID 主键存 `char(36)`，并设置 `hibernate.type.preferred_uuid_jdbc_type=CHAR`；不要用默认的 `binary(16)`。
- 时间统一存 UTC：JDBC URL 带 `connectionTimeZone=UTC`，并设置 `hibernate.jdbc.time_zone=UTC`。
- `username` 使用 `utf8mb4_bin`，保持大小写敏感。
- JSON 列只做整份读写，不使用 PG 专有的 JSON 路径语法。
