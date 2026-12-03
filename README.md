# Student Union 后端

Java 25、Spring Boot 4.2.0、Spring Data JDBC 与 Spring Modulith 2.2.0 后端。第二阶段提供地区切换、车库筛选与搜索、档案详情、会员实拍、专区和站点内容浏览。

## 本地启动

在安装 Java 25 的机器上启动 PostgreSQL 17，再用 Maven Wrapper 运行应用。使用独立的本地开发数据库加载联调数据。

```sh
docker compose up -d postgres
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,seed
```

使用 Podman 时，数据库启动命令为 `podman compose up -d postgres`。Compose 通过本机回环地址提供数据库服务。使用其他库、账号或端口时，通过 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 覆盖连接配置。生产部署激活 `prod` 并注入这三个变量。默认 Flyway 目录包含 V1 至 V4 的表结构，本地额外启用 `seed` 时执行演示数据迁移。`prod` 与 `test` 均屏蔽种子位置，包括混合 Profile。

打开 [Swagger UI](http://localhost:8080/swagger-ui.html)，选择接口并点击 **Try it out**。可选请求头 `X-City-Code` 填 `cd` 或 `cq`，留空走域名映射和默认城市。浏览接口仅接受已启用的城市。种子的联系方式和媒体 URL 为演示占位地址。

```sh
curl -s -H 'X-City-Code: cd' 'http://localhost:8080/api/v1/public/listings?sort=PRICE_ASC'
curl -s 'http://localhost:8080/api/v1/public/listings/legacy/cd/101'
curl -s -H 'X-City-Code: cq' 'http://localhost:8080/api/v1/public/collections'
curl -i 'http://localhost:8080/api/v1/listings/CD-101/real-shots'
```

成都种子含 3 份公开档案和 7 个专区。旧编号 `101` 指向 `CD-101`，该详情包含两档报价、一项禁用联系方式、两项公开媒体和 1 项会员实拍的计数。`CD-PENDING` 与 `CD-OFF` 返回 404。重庆有 1 份公开档案，专区和娱乐栏目为空。阶段二沿用认证接入点 `AuthPlaceholderSeam`，默认启动时匿名实拍请求返回 401。已认证会员的响应和无实拍空态由安全切片测试覆盖。

## 浏览 API

下表均为 GET，公开路由以 `/api/v1/public` 为前缀。

| 用途 | 公开路径 |
| --- | --- |
| 地区面板、当前城市行政区 | `/regions`、`/regions/current/districts` |
| 车库分页、筛选面板 | `/listings`、`/listings/filters` |
| 搜索候选、搜索结果 | `/listings/suggest?q=...`、`/listings/search?q=...` |
| 公开档案、旧路径解析 | `/listings/{displayCode}`、`/listings/legacy/{cityCode}/{displayCode}` |
| 专区入口、详情、档案分页 | `/collections`、`/collections/{slug}`、`/collections/{slug}/listings` |
| 生效通知、公告流与详情 | `/notices/active`、`/announcements`、`/announcements/{id}` |
| 常见问题、娱乐频道与详情 | `/faqs?q=...`、`/entertainments?category=ALL`、`/entertainments/{id}` |

会员实拍使用独立的认证路由 `GET /api/v1/listings/{displayCode}/real-shots`。公开卡片和详情仅投影 PUBLIC 媒体 URL。详情中的联系入口限于经审核可公开的渠道链接。

- 分页从 0 开始，默认 20 条，最大 100 条，允许的最大偏移为 10,000。页结构含 `items`、`query` 和 `totalElements`。
- 车库接受 `districtId`、`tagIds`（重复参数或逗号分隔）、`quickTagCode`、`availability`、`sort`、`page` 和 `size`。同组标签取 OR，跨组取 AND。跨城或已停用行政区返回 400。已发布档案仍可展示原行政区名称。
- 默认排序为 `TIME_DESC`，另支持 `TIME_ASC`、`PRICE_ASC` 和 `PRICE_DESC`。同值按 `id DESC` 排序。卡片起步价取人民币档位中的最低整数金额，仅有外币或暂无报价时两种价格排序均排在末尾。
- 搜索对编号、花名、地标和行政区做大小写不敏感的字面匹配。首尾空白会去除，关键词须有 1 至 80 个 Unicode 码点。精确编号优先，候选最多 10 条。搜索结果的 `results.totalElements` 是完整命中数。
- 规则专区要求档案命中全部已配置的启用标签，空规则匹配零份档案。混合专区合并并去重，手工选入的档案优先按编辑顺序展示。
- 通知采用左闭右开时间窗。公告先按置顶与置顶序号，再按发布时间、ID 倒序。发布满 72 小时移除 `isNew`。FAQ 搜索问题和解答。娱乐频道的 `featured` 与普通分页 `posts` 分别返回，分类参数缺省或为 `ALL` 时查询全部。

## 验证

```sh
./mvnw clean test
```

默认执行架构守卫、领域单元测试、MockMvc 切片和 PostgreSQL 持久化测试。架构文档生成到 `target/spring-modulith-docs`。Testcontainers 使用独立的 PostgreSQL 17，自动化测试使用专属样本。容器服务不可用时持久化测试自动跳过。Rootless Podman 可在启动用户级 `podman.socket` 后运行以下命令。

```sh
DOCKER_HOST="unix://${XDG_RUNTIME_DIR}/podman/podman.sock" TESTCONTAINERS_RYUK_DISABLED=true ./mvnw clean test
```

模块依赖、合规审核与安全边界见[架构约定](docs/ARCHITECTURE.md)。
