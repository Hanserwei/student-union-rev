# Student Union 后端

第一阶段提供 Java 25、Spring Boot 4.2.0、Spring Modulith 2.2.0 的工程骨架。Flyway 管理 PostgreSQL 上的事件发布表。公开探针为 `GET /api/v1/public/ping`。

## 本地启动

安装 Java 25，并使用 Docker Compose 或 Podman Compose 启动开发数据库。

```sh
docker compose up -d postgres
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
curl -i -H 'X-City-Code: cq' http://localhost:8080/api/v1/public/ping
```

使用 Podman 时可执行 `podman compose up -d postgres`。Compose 将 PostgreSQL 17 暴露在本机回环地址。修改 Compose 的数据库名、用户名、密码或端口时，通过 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 同步配置应用。

`dev` 下可访问 [Swagger UI](http://localhost:8080/swagger-ui.html)。部署时激活 `prod`，并注入 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`。

## 验证

```sh
./mvnw clean test
```

默认运行架构守卫、领域单元测试、MockMvc 切片测试和 PostgreSQL 持久化集成测试。架构守卫生成 `target/spring-modulith-docs` 模块文档。持久化测试通过 Testcontainers 启动独立 PostgreSQL 17 容器，使用 `@ServiceConnection` 注入连接信息，在 Docker 兼容容器服务不可用时自动跳过。

参阅 [架构约定](docs/ARCHITECTURE.md) 了解模块边界、事件处理、城市上下文与鉴权设计。
