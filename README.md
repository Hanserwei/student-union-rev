# Student Union 后端

Java 25、Spring Boot 4.2.0、Spring Data JDBC 与 Spring Modulith 2.2.0 后端。支持地区与档案浏览、会员会话、Telegram 绑定、邀请和收藏，带私有审核凭证的报告提交与公开阅读，以及会员积分、信誉、发言排行和积分竞拍。

## 本地启动

在安装 Java 25 的机器上启动 PostgreSQL 17，再用 Maven Wrapper 运行应用。使用独立的本地开发数据库加载联调数据。

```sh
docker compose up -d postgres
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,seed
```

使用 Podman 时，数据库启动命令为 `podman compose up -d postgres`。Compose 通过本机回环地址提供数据库服务。使用其他库、账号或端口时，通过 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 覆盖连接配置。生产部署激活 `prod` 并注入这三个变量。默认 Flyway 目录包含 V1 至 V9 的表结构，本地额外启用 `seed` 时执行演示数据迁移。`prod` 与 `test` 均屏蔽种子位置，包括混合 Profile。

打开 [Swagger UI](http://localhost:8080/swagger-ui.html)，选择接口并点击 **Try it out**。可选请求头 `X-City-Code` 填 `cd` 或 `cq`，留空走域名映射和默认城市。浏览接口仅接受已启用的城市。种子的联系方式和媒体 URL 为演示占位地址。

```sh
curl -s -H 'X-City-Code: cd' 'http://localhost:8080/api/v1/public/listings?sort=PRICE_ASC'
curl -s 'http://localhost:8080/api/v1/public/listings/legacy/cd/101'
curl -s -H 'X-City-Code: cq' 'http://localhost:8080/api/v1/public/collections'
curl -i 'http://localhost:8080/api/v1/listings/CD-101/real-shots'
```

成都种子含 3 份公开档案和 7 个专区。旧编号 `101` 指向 `CD-101`，该详情包含两档报价、一项禁用联系方式、两项公开媒体和 1 项会员实拍的计数。`CD-PENDING` 与 `CD-OFF` 返回 404。重庆有 1 份公开档案，专区和娱乐栏目为空。使用会员会话可读取实拍。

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

## 账号、收藏、凭证与报告 API

以下路径均以 `/api/v1` 为前缀。写请求（包括公开注册、登录、上传和游客提交）均需 CSRF Cookie 和请求头。

| 方法 | 路径 | 访问及用途 |
| --- | --- | --- |
| POST | `/public/auth/register` | 公开，注册并签发会话，支持邀请码及 Telegram 回流令牌 |
| POST | `/public/auth/login` | 公开，用户名与密码登录 |
| POST | `/public/auth/telegram/login` | 公开，提交 Widget 原始字段，返回登录结果或一次性注册令牌 |
| POST | `/auth/logout` | 会员，吊销当前会话并清除 Cookie |
| GET | `/me` | 会员，个人资料、角色、邀请与收藏摘要 |
| POST | `/me/telegram/bind` | 会员，绑定已签名的 Telegram 身份 |
| GET | `/me/invites` | 会员，邀请码、生效数、待绑定数与脱敏记录分页 |
| GET | `/me/favorites` | 会员，当前仍可公开的收藏卡片分页 |
| PUT、DELETE | `/me/favorites/{displayCode}` | 会员，在当前城市幂等收藏或取消，返回 204 |
| GET | `/me/favorites/status?listingIds=…` | 会员，查询最多 100 个档案的收藏状态 |
| POST | `/public/media/review-evidences` | 游客或会员，表单字段 `file` 上传单张图片，201 返回认领令牌 |
| GET | `/public/reports/form-options` | 公开，结构化预设、成年区间、评分说明与凭证张数上限 |
| GET | `/public/listings/{displayCode}/reports` | 公开，当前城市档案的已核验报告分页 |
| GET | `/public/reports/{reportId}` | 公开，已核验且关联档案可见的报告详情 |
| POST | `/public/listings/{displayCode}/reports` | 游客或会员，提交体验和凭证认领信息，201 返回待审回执 |
| GET | `/me/reports` | 会员，本人所有审核状态的报告分页 |

### Cookie 与 SPA CSRF 联调

启用 `dev,seed` 后，`demo_river` 与 `demo_pine` 均可用本地密码 `LocalDemo2026!` 登录。两者均为普通会员。`demo_river` 的邀请码为 `RIVER2026`，两人均已完成示例 Telegram 绑定，各有 2,300 可用积分和 5 信誉，可在进行中的工兵资格场次直接测试出价。成都 `CD-101` 可用于对照公开报告和作者本人可见的待审、驳回记录。

```sh
api=http://localhost:8080/api/v1
jar=$(mktemp)
curl --fail -sS -c "$jar" "$api/public/ping" >/dev/null
xsrf() { awk '$6 == "XSRF-TOKEN" {print $7}' "$jar"; }
curl --fail -sS -b "$jar" -c "$jar" -H "X-XSRF-TOKEN: $(xsrf)" \
  -H 'Content-Type: application/json' --data '{"username":"demo_river","password":"LocalDemo2026!"}' \
  "$api/public/auth/login"
curl --fail -sS -b "$jar" "$api/me"
curl --fail -sS -b "$jar" -c "$jar" "$api/public/ping" >/dev/null
curl --fail -sS -b "$jar" -H "X-XSRF-TOKEN: $(xsrf)" -H 'X-City-Code: cd' \
  -X PUT "$api/me/favorites/CD-103"
curl --fail -sS -b "$jar" "$api/me/favorites?page=0&size=20"
curl --fail -sS -b "$jar" -c "$jar" -H "X-XSRF-TOKEN: $(xsrf)" -X POST "$api/auth/logout"
rm -f "$jar"
```

会话默认保存 7 天，Cookie 名为 `SU_SESSION`，使用 `HttpOnly`、`SameSite=Lax` 和 `Path=/`。生产默认要求 HTTPS。登录和注销都会清理原有 CSRF Cookie，之后的写请求应先 GET 公开探针取得新值。Telegram 通过 `app.identity.telegram.bot-token` 注入 Bot 密钥。需要人机验证的部署启用 `app.identity.captcha.enabled=true` 并提供 `HumanVerificationPort` 实现；缺少供应商时注册会返回业务错误。

私有凭证根目录由 `app.media.private-evidence-root` 指定，需要独立于静态资源及反向代理的公开目录。预建目录应由服务账号拥有，权限为 `0700`。默认保留期 30 天，单文件上限 10 MB，每篇报告最多认领 9 张。种子的历史凭证已过保留期，联调库只保存核验记录。

## 验证

```sh
./mvnw clean test
```

默认执行架构守卫、领域单元测试、MockMvc 切片和 PostgreSQL 持久化测试。架构文档生成到 `target/spring-modulith-docs`。Testcontainers 使用独立的 PostgreSQL 17，自动化测试使用专属样本。容器服务不可用时持久化测试自动跳过。Rootless Podman 可在启动用户级 `podman.socket` 后运行以下命令。

```sh
DOCKER_HOST="unix://${XDG_RUNTIME_DIR}/podman/podman.sock" TESTCONTAINERS_RYUK_DISABLED=true ./mvnw clean test
```

模块依赖、合规审核与安全边界见[架构约定](docs/ARCHITECTURE.md)。
