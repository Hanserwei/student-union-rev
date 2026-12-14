# Student Union 后端

Java 25、Spring Boot 4.2.0、Spring Data JDBC 与 Spring Modulith 2.2.0 后端。支持地区与档案浏览、会员会话、Telegram 绑定、邀请和收藏，带私有审核凭证的报告提交与公开阅读，以及会员积分、信誉、发言排行和积分竞拍。

## 本地启动

在安装 Java 25 的机器上启动 PostgreSQL 19.0，再用 Maven Wrapper 运行应用。Compose 将新开发数据库存入 `postgres-19-data` 卷，挂载点为 `/var/lib/postgresql`。

```sh
docker compose up -d postgres
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,seed
```

使用 Podman 时，数据库启动命令为 `podman compose up -d postgres`。Compose 通过本机回环地址提供数据库服务。使用其他库、账号或端口时，通过 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 覆盖连接配置。生产部署激活 `prod`，注入这三个变量并配置公开媒体的 HTTPS 基址。即使同时激活 `dev`，`prod` 也始终使用生产数据源配置、关闭 Springdoc 并保留 Secure 会话 Cookie。默认 Flyway 目录包含 V1 至 V28 的表结构、索引、后台会员只读视图、异步传输任务表、Telegram Bot 状态表和审核约束，本地额外启用 `seed` 时执行演示数据迁移。`prod` 与 `test` 均屏蔽种子位置，包括混合 Profile。

打开 [Swagger UI](http://localhost:8080/swagger-ui.html)，选择接口并点击 **Try it out**。可选请求头 `X-City-Code` 填 `cd` 或 `cq`，留空走域名映射和默认城市。浏览接口仅接受已启用的城市。种子的联系方式和媒体 URL 为演示占位地址。

```sh
curl -s -H 'X-City-Code: cd' 'http://localhost:8080/api/v1/public/listings?sort=PRICE_ASC'
curl -s 'http://localhost:8080/api/v1/public/listings/legacy/cd/101'
curl -s -H 'X-City-Code: cq' 'http://localhost:8080/api/v1/public/collections'
curl -i 'http://localhost:8080/api/v1/listings/CD-101/real-shots'
```

成都种子含 3 份公开档案和 7 个专区。旧编号 `101` 指向 `CD-101`，该详情包含两档报价、一项禁用联系方式、两项公开媒体和 1 项会员实拍的计数。`CD-PENDING` 与 `CD-OFF` 返回 404。重庆有 1 份公开档案，专区和娱乐栏目为空。使用会员会话可读取实拍。

前端可直接使用仓库中的 [OpenAPI 3.1 契约](docs/openapi-v1.json)。快照使用同源服务地址；开发模式下也可从运行实例的 `/v3/api-docs` 获取。写请求遵循下文的 Cookie 与 CSRF 流程。

后台运营和审核工作台使用独立路由。城市范围、版本校验和私有文件见[地区、档案与内容管理](docs/ARCHITECTURE.md#地区档案与内容管理)。会员治理、人工调账、运营配置和竞拍交割见[账号、激励与竞拍管理](docs/ARCHITECTURE.md#账号激励与竞拍管理)。凭证运维、事件重投及各工作台统计见[后台运维与统计](docs/ARCHITECTURE.md#后台运维与统计)。

### Telegram Bot 部署

Bot 默认关闭。通过部署环境设置 `TELEGRAM_BOT_ENABLED=true` 和 `TELEGRAM_BOT_TOKEN`，与站内 Telegram 登录密钥分开管理。按需设置 `TELEGRAM_BOT_CONSOLE_BASE_URL` 指向 HTTPS 控制台根地址，例如 `https://console.example.org`，不要追加 `/admin` 或 `/review`。

- **Webhook** 反向代理和应用的 JSON 容量上限统一为 1 MiB。默认使用 `TELEGRAM_BOT_MODE=webhook`。配置独立随机的 `TELEGRAM_BOT_WEBHOOK_SECRET_TOKEN`，注册 `POST /api/v1/integrations/telegram/webhook` 时使用同一 `secret_token`。
- **Long Polling** 先移除已注册的 Webhook，设置 `TELEGRAM_BOT_MODE=polling` 和稳定的 `TELEGRAM_BOT_POLLING_BOT_KEY`，每个 Bot 只启一个轮询实例。
- **可选自动任务** 用 `TELEGRAM_BOT_SPEECH_ENABLED=true` 和 `TELEGRAM_BOT_SPEECH_GROUP_IDS`（逗号分隔）开启群发言统计。`TELEGRAM_BOT_NOTIFICATIONS_ENABLED` 和 `TELEGRAM_BOT_HEALTH_ALERTS_ENABLED` 分别启用业务私聊和健康告警。仅在需要公开播报时填写 `TELEGRAM_BOT_BROADCAST_CHANNEL_ID`。

两种模式启用后都必须配置出站 Token。`TELEGRAM_BOT_POLLING_BOT_KEY` 同时标识轮询游标、私聊更新、群消息和异步投递，同一 Bot 的各实例及模式切换应沿用该别名。V22 扩展投递队列和事务去重，升级时先停止旧实例，避免新旧采集逻辑并行写入。升级前已经关闭的历史榜单不会自动重新发奖。

外部发送结果未知时，队列保留 `REVIEW` 状态供对账。运维批次中断时请结合处理收据的 `trace_id` 核对已提交审计，避免重复执行。详见[状态保留与故障处理](docs/ARCHITECTURE.md#投递状态与清理)。

V27 为投递队列增加领取标识和竞拍场次标识。升级前没有场次标识的上架通知会跳过，旧版投稿和交割事件仍可重投。升级前已经选择停用预设且尚未提交的驳回卡片须重新发起。

绑定 Telegram 的有效 ADMIN 或 REVIEWER 可私聊发送 `/start` 打开工作台，通过 `/help` 查看命令速查。完整指令、权限与配置见 [Telegram Bot 运营集成](docs/ARCHITECTURE.md#telegram-bot-运营集成)。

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

会员实拍使用独立的认证路由 `GET /api/v1/listings/{displayCode}/real-shots`。列表给出同源的原图和缩略图路径。文件 GET 每次按会话和当前档案可见性鉴权。生产将已授权文件存为 `app.catalog.member-media-root/<媒体 UUID>/original.<扩展名>` 或 `thumbnail.<图片扩展名>`，将该目录置于服务端私有存储。公开卡片和详情仅投影 PUBLIC 媒体 URL。详情中的联系入口限于经审核可公开的渠道链接。

- 分页从 0 开始，默认 20 条，最大 100 条，允许的最大偏移为 10,000。页结构含 `items`、`query` 和 `totalElements`。
- 车库接受 `districtId`、`tagIds`（重复参数或逗号分隔）、`quickTagCode`、`availability`、`sort`、`page` 和 `size`。同组标签取 OR，跨组取 AND。跨城或已停用行政区返回 400。已发布档案仍可展示原行政区名称。
- 默认排序为 `TIME_DESC`，另支持 `TIME_ASC`、`PRICE_ASC` 和 `PRICE_DESC`。同值按 `id DESC` 排序。卡片起步价取人民币档位中的最低整数金额，仅有外币或暂无报价时两种价格排序均排在末尾。
- 搜索对编号、花名、地标和行政区做大小写不敏感的字面匹配。首尾空白会去除，关键词须有 1 至 80 个 Unicode 码点。精确编号优先，候选最多 10 条。搜索结果的 `results.totalElements` 是完整命中数。
- 规则专区要求档案命中全部已配置的启用标签，空规则匹配零份档案。混合专区合并并去重，手工选入的档案优先按编辑顺序展示。
- 通知采用左闭右开时间窗。公告先按置顶与置顶序号，再按发布时间、ID 倒序。发布满 72 小时移除 `isNew`。FAQ 返回分类和关键词。娱乐频道的 `featured` 与普通分页 `posts` 分别返回，`categories` 提供当前城市可展示的分类，分类参数缺省或为 `ALL` 时查询全部。

## 账号、收藏、凭证与报告 API

以下路径均以 `/api/v1` 为前缀。写请求（包括公开注册、登录、上传和游客提交）均需 CSRF Cookie 和请求头。

| 方法 | 路径 | 访问及用途 |
| --- | --- | --- |
| GET | `/public/auth/registration-challenge` | 注册页读取验证码开关、公开站点键及动作 |
| POST | `/public/auth/register` | 公开，注册并签发会话，支持邀请码及 Telegram 回流令牌 |
| POST | `/public/auth/login` | 公开，用户名与密码登录 |
| POST | `/public/auth/telegram/login` | 公开，提交 Widget 原始字段，返回登录结果或一次性注册令牌 |
| POST | `/auth/logout` | 会员，吊销当前会话并清除 Cookie |
| GET | `/me` | 会员，个人资料、角色、邀请与收藏摘要 |
| PATCH | `/me/display-name` | 会员，以 `displayName` 修改卡片标题和公开署名。昵称可重复，成功返回 204 |
| POST | `/me/avatar/telegram` | 会员，使用当前绑定的最近一次经验证的 Telegram 头像，成功返回 204，无可用照片返回 409 |
| PUT | `/me/avatar` | 会员，使用 multipart 字段 `file` 上传不超过 5 MiB 的 JPEG 或 PNG，成功返回 204 |
| GET | `/public/avatars/{avatarId}` | 公开读取当前上传的头像，返回处理后的 PNG；替换后的旧标识返回 404 |
| POST | `/me/telegram/bind` | 会员，绑定已签名的 Telegram 身份 |
| GET | `/me/invites` | 会员，邀请码、生效数、待绑定数与脱敏记录分页 |
| GET | `/me/favorites` | 会员，当前仍可公开的收藏卡片分页 |
| PUT、DELETE | `/me/favorites/{displayCode}` | 会员，在当前城市幂等收藏或取消，返回 204 |
| GET | `/me/favorites/status?listingIds=…` | 会员，查询最多 100 个档案的收藏状态 |
| POST | `/public/media/review-evidences` | 游客或会员，表单字段 `file` 上传单张图片，201 返回认领令牌 |
| GET | `/public/reports/form-options` | 公开，结构化字段、年龄段建议、评分说明与凭证张数上限 |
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

会话默认保存 7 天，Cookie 名为 `SU_SESSION`，使用 `HttpOnly`、`SameSite=Lax` 和 `Path=/`。生产默认要求 HTTPS。登录和注销都会清理原有 CSRF Cookie，之后的写请求应先 GET 公开探针取得新值。Telegram 登录与绑定通过 `app.identity.telegram.bot-token` 注入验签密钥，Bot 消息收发单独使用 `app.telegram-bot.bot-token`。

私有凭证根目录由 `app.media.private-evidence-root` 指定，需要独立于静态资源及反向代理的公开目录。预建目录应由服务账号拥有，权限为 `0700`。默认保留期 30 天，单文件上限 10 MB，每篇报告最多认领 9 张。种子的历史凭证已过保留期，联调库只保存核验记录。

### 管理端上传公开媒体

管理员登录并取得 SPA CSRF 值后，可在创建或编辑表单中调用 `POST /api/v1/admin/media/public`。请求使用 `multipart/form-data`，无需档案 ID 或城市头。主文件字段为 `file`，`mediaType` 取 `IMAGE` 或 `VIDEO`。图片支持 JPEG、PNG、WebP、GIF，默认上限 10 MiB。视频支持 MP4、WebM，默认上限 50 MiB。`thumbnail` 可省略，提供时遵循图片限制。用途 `usage` 默认为 `LISTING_PUBLIC`，封面也可选择 `CONTENT_COVER`、`COLLECTION_COVER`、`ACTIVITY_COVER` 或 `AUCTION_COVER`。

使用已登录管理员的 Cookie 文件和前文的 `xsrf` 函数即可测试视频上传。

```sh
curl --fail-with-body -b "$jar" -H "X-XSRF-TOKEN: $(xsrf)" \
  -F file=@clip.mp4 -F mediaType=VIDEO -F thumbnail=@poster.jpg \
  "$api/admin/media/public"
```

成功返回 201。将响应的 `url` 和可空的 `thumbnailUrl` 原样填入表单。响应还含 `mediaType`、`objectKey`、`thumbnailObjectKey`、`contentType`、`sizeBytes` 和 UTC `uploadedAt`。本地默认将对象写入 `./var/public-media`，返回 `/api/v1/public/media/<用途>/<年>/<月>/<UUID>.<扩展名>`。文件上传后即可公开读取，运营人员应只上传已获准公开的素材。档案发布仍执行原有合规审核。

本地存储可通过 `app.media.public-storage.local-root` 调整目录。图片和视频上限分别由同一配置下的 `image-max-size` 和 `video-max-size` 控制。生产环境必须提供无凭据的绝对 HTTPS 基址。使用本地存储和同源反代时，可设 `PUBLIC_STORAGE_BASE_URL=https://www.example.org/api/v1/public/media`。

#### 部署 Cloudflare R2

1. 在 R2 创建一个 `PUBLIC` 素材专用 Bucket，使用默认管辖区。会员实拍和私有审核凭证继续使用各自的私有存储。
2. 在 Bucket 的 **Settings → Custom Domains** 绑定同一 Cloudflare 账户下的媒体域名，例如 `media.example.org`，等待状态变为 **Active**。生产使用此域名对外提供匿名 HTTPS 读取。Cloudflare 提供的 `r2.dev` 公共开发地址可用于联调，有速率限制。[R2 公开 Bucket 文档](https://developers.cloudflare.com/r2/buckets/public-buckets/)
3. 在 **R2 → Manage API Tokens** 为后端创建 R2 API Token，权限选 **Object Read & Write**，范围仅选上面的 Bucket。将创建结果中的 **Access Key ID** 和 **Secret Access Key** 保存到部署平台的密钥管理中。后端使用这对 S3 密钥签名。[R2 凭据与权限](https://developers.cloudflare.com/r2/api/tokens/)

将下表六项环境变量注入后端进程并重新启动。

| 环境变量 | 填写内容 |
| --- | --- |
| `PUBLIC_STORAGE_PROVIDER` | `r2` |
| `PUBLIC_STORAGE_BASE_URL` | 匿名读基址，如 `https://media.example.org`。直连 Bucket 自定义域名时使用域名根地址。 |
| `R2_ACCOUNT_ID` | 该 Bucket 所属的 Cloudflare Account ID |
| `R2_BUCKET` | 专用 Bucket 的完整名称，如 `student-union-public-media` |
| `R2_ACCESS_KEY_ID` | 密钥管理中保存的 Access Key ID |
| `R2_SECRET_ACCESS_KEY` | 密钥管理中保存的 Secret Access Key |

使用上方的管理员上传命令提交一份获准公开的素材。收到 201 后，核对 `url` 等于公开基址后拼接 `/` 和 `objectKey`，并执行 `curl -fsSI '<回执中的 url>'`。预期匿名读取返回 200，`Content-Type` 和 `Content-Length` 与回执中的 `contentType` 和 `sizeBytes` 一致。后台存储失败返回 503，可按响应头 `X-Request-Id` 排查。若上传成功但地址无法读取，核对自定义域名的绑定状态及其对应的 Bucket。

### 注册保护与代理

`prod` 默认开启 Turnstile。启动前须配置 `app.identity.captcha.site-key` 和 `app.identity.captcha.secret-key`，缺少任一项会终止启动。开发环境按需设置 `app.identity.captcha.enabled=true`。前端从 `GET /api/v1/public/auth/registration-challenge` 读取公开的 `siteKey`、`action`、`chinaEndpoint`。服务端核对注册专用动作并校验一次性令牌，验证依赖不可用时注册返回 503。 [Turnstile 服务端校验](https://developers.cloudflare.com/turnstile/get-started/server-side-validation/)

全球组件使用 `challenges.cloudflare.com`。启用 `app.identity.captcha.china-endpoint=true` 须配置 Enterprise 中国区域组件及配套密钥，浏览器脚本和后端 Siteverify 都使用 `challenges.cloudflare-cn.com`，后端验证流量须从中国大陆地址发出。 [Cloudflare 中国区域接入要求](https://developers.cloudflare.com/turnstile/get-started/turnstile-in-china/)

每个应用进程默认允许每个来源 IP 在首次尝试后的 10 分钟内提交 10 次注册。成功、字段错误和挑战失败均计数。最多同时记录 10,000 个地址，达到容量时新地址须等待最早窗口结束。超过配额返回 429 `RATE_LIMITED`，`Retry-After` 给出等待秒数。`app.identity.registration-rate-limit` 下可配置 `max-attempts`、`window`、`max-addresses`。共享出口用户共用配额，多实例分别计数，重启进程会重置窗口。

直连部署沿用 `server.request.header.forwarded.strategy=none`，按 TCP 对端地址计数。单层 Nginx 与 Java 在同一受信任主机时，将 Java 绑定至 `127.0.0.1`，设 `server.request.header.forwarded.strategy=web-server`、`server.tomcat.remoteip.internal-proxies=127.0.0.1/32`。在 Nginx 的 API 反代位置设置以下头，让容器取得实际连接地址，同时保留真实的 HTTPS 与主机信息。经过 CDN 或多级代理时须先在入口验证上游地址并恢复真实客户端地址。

```nginx
proxy_set_header Host $host;
proxy_set_header Forwarded "";
proxy_set_header X-Forwarded-For $remote_addr;
proxy_set_header X-Forwarded-Proto $scheme;
proxy_set_header X-Forwarded-Host $host;
proxy_set_header X-Forwarded-Port $server_port;
```

纯内网部署应先确认浏览器与后端分别能够访问所选区域的脚本与验证服务。完全离线且没有站点密钥时，先在所有入口关闭注册 POST 并限制应用端口只能从这些入口访问，再显式将 `app.identity.captcha.enabled=false` 启动服务，已有账号仍可登录。恢复公开注册前须先启用验证并检查挑战端点。若需离线自助注册，可扩展 `HumanVerificationPort` 接入自托管挑战，配套服务端随机签发、短时有效、一次性原子核销、独立尝试次数以及可访问的替代交互。简单算术题容易自动求解，PoW 会增加低端手机耗时，二者均需保留 IP 配额。当前实现没有离线供应商；网络错误始终保留验证要求。

## 会员页和审核联调

| 页面 / 操作 | 联调契约 |
| --- | --- |
| 档案、收藏 | 档案年龄 `profile.age` 选填，填写时为非负整数。详情返回可空的 `age`、`heightCm`、`weightDescription`、`cupDescription`、`publicVerifiedOn`，卡片允许 UNKNOWN 状态。收藏卡自带 `tags`。 |
| 提交报告 | 使用 `form-options.fields` 读取字段名、输入类型、必填、限长和预设值。身高、体重（`weightLabel`）、体型、照片相似度及服务项支持手填。年龄段 `ageBracket` 为选填单行文本，去除首尾空白后最多 80 个 Unicode 码点，空白按未填写处理。`ageBrackets` 仅供回填。每张凭证先单独上传，再随报告提交一次性认领信息。 |
| 我的邀请 | 同时读取 `GET /api/v1/me/invites` 和 `GET /api/v1/me/incentives/referral-rewards`。后者的 `earnedPoints` 是本人已入账的邀请积分。 |
| 个人周榜 | `weekly-ranking` 提供按 UTC 日期排列的近七日数据，`ranking-rewards` 提供日结采用的名次区间和积分，均位于 `/api/v1/me/incentives` 下。 |
| 拍卖详情 | 详情展示最高的十笔出价。历史明细通过 `GET /api/v1/auctions/{auctionId}/bids?size=20` 获取，使用响应的 `nextBeforeAmount` 作为下一页的 `beforeAmount`。中标后人工联系、领取时限按场次的规则文案展示。 |
| 核验档案 | 向 `POST /api/v1/review/listings/{listingId}/verify` 提交 `contentLawful`、`publicationAuthorized` 和 `expectedVersion`，可附 `note`。两项确认均须为 `true`，核验通过后由管理员单独发布。 |
| 审核报告 | 审核员在授权城市使用 `GET /api/v1/review/reports` 获取待审队列，按 ID 获取详情，并用 POST 提交 `approve`、`reject` 或 `revoke`。三个操作均须提交读取详情时的非负 `expectedVersion`，版本冲突返回 409。批准时 `contentLawful` 和 `publicationAuthorized` 均须为 `true`，另须分别提交 `evidenceVerified`、`authorizedMediaBonus` 和 `publicSignatureAuthorized`。报告详情的 `verification` 包含独立核验时间及获授权的公开署名。 |
| FAQ 管理 | 创建和整包修订都须提交 `category` 和 `keywords`。无分类传 `""`，无关键词传 `[]`。 |
| 审核预览 | 已就绪且属于本报告的凭证通过 `GET /api/v1/review/reports/{reportId}/evidences/{assetId}/content` 读取 PNG。私有文件处理默认每 10 秒扫描，可配置 `app.media.lifecycle.enabled` 与 `scan-delay`。 |
| 可信数据同步 | 管理员使用 `PUT /api/v1/admin/incentives/speech-samples` 接收已绑定 Telegram 身份的日累计采样，通过 `PUT /api/v1/admin/incentives/tasks/{taskId}/members/{userId}/progress` 写入任务累计进度。两个写入口均验证管理员会话与 CSRF，部署的采集服务负责提供实际数据。 |

升级到 V23 时，先更新后端和数据库，再切换前端表单。档案核验与报告批准请求均移除 `adultVerified`，报告年龄段控件从必填单选改为选填文本。原有年龄、年龄段和审核记录保持不变。旧版后端无法读取部分新格式数据，滚动部署期间须等旧实例退出后再提交新格式。

本地启动后重新导出接口契约可执行以下命令。快照同时包含审核和数据同步路由，普通会员的可访问范围由各操作的权限要求和服务端角色校验决定。

```sh
curl -fsS http://localhost:8080/v3/api-docs | python -m json.tool --sort-keys --no-ensure-ascii --indent 2 > docs/openapi-v1.json
```

生产使用 `prod` 时启用拍卖到期扫描和 UTC 日榜结算。多城市域名在 `app.city-domains` 中配置。已入账的积分流水只追加，报告奖励按审核事实记账，具体口径见 [奖励规则](docs/ARCHITECTURE.md#奖励入账与徽章)。

管理端异步任务支持审计和会员导出、发言采样导入以及[车库资料包导入](docs/ARCHITECTURE.md#车库资料包导入)。发言采样仅支持 `writeStrategy` 参数，传入 `dryRun` 会返回 400。车库支持 ZIP、JSON、预检与逐文件暂存，见[清单协议](docs/catalog-bundle-v1.schema.json)。接口示例、批写幂等规则、文件保留期及压测策略配置见[异步导入导出任务中心](docs/ARCHITECTURE.md#异步导入导出任务中心)。

V28 为暂存实拍清理增加失败退避，原到期时间不变。删除失败从 5 分钟起退避，最长 6 小时。已过期的实拍不能再认领。

默认导入允许 1 个任务运行、32 个等待。按每份 512 MiB 计，仅原件就可能占用 **16.5 GiB**。还需计入上传接收、保留期内的附件、媒体暂存、导出和错误回执。监测工作卷可用空间，并按容量调整 `APP_TRANSFER_QUEUE_CAPACITY`、`APP_TRANSFER_MAX_UPLOAD_SIZE` 及代理限制。接收前发现可用空间不足时返回 503，此检查不为并发上传预留空间。

## 导入导出压测

`scripts/benchmark/smoke.sh var/benchmark/smoke-100k` 在独立的 PostgreSQL 19 实例上验收十万行导入、审计导出、错误回执和每秒采样。百万行造数、策略切换、重置步骤和指标口径见[压测手册](scripts/benchmark/README.md)。

## 验证

```sh
./mvnw clean test
```

默认执行架构守卫、领域单元测试、MockMvc 切片和 PostgreSQL 持久化测试。架构文档生成到 `target/spring-modulith-docs`。Testcontainers 使用独立的 PostgreSQL 19.0 容器和专属样本。Flyway 12.11.0 会提示 19.0 高于其已验证版本，并继续执行迁移校验。容器服务不可用时持久化测试自动跳过。Rootless Podman 可在启动用户级 `podman.socket` 后运行以下命令。

```sh
DOCKER_HOST="unix://${XDG_RUNTIME_DIR}/podman/podman.sock" TESTCONTAINERS_RYUK_DISABLED=true ./mvnw clean test
```

模块依赖、合规审核与安全边界见[架构约定](docs/ARCHITECTURE.md)。
