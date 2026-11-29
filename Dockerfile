# syntax=docker/dockerfile:1

# 1. 前端：构建静态产物，稍后打进 jar 的 static/ 目录
FROM node:24-alpine AS frontend
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# 2. 后端：把前端产物放进 classpath 的 static/，再打可执行 jar
FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /app
COPY pom.xml ./
# 先只拷 pom 预热依赖层，改源码时不必重新下载
RUN mvn -B -q dependency:go-offline
COPY src ./src
COPY --from=frontend /app/frontend/dist ./src/main/resources/static
RUN mvn -B -q -DskipTests package

# 3. 运行时：只带 JRE，非 root 用户
FROM eclipse-temurin:21-jre-jammy
# curl 供容器健康检查访问 Actuator readiness
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app && useradd --system --gid app --home-dir /app app
WORKDIR /app
COPY --from=backend --chown=app:app /app/target/*.jar app.jar
USER app
EXPOSE 7302
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
