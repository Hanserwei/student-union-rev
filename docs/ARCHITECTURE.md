# 后端架构

## 模块与依赖

箭头从调用方指向允许依赖的模块。

```mermaid
flowchart LR
    region --> shared
    catalog --> shared
    content --> shared
    media --> shared
    identity --> shared
    report --> shared
    incentive --> shared
    auction --> shared
    catalog --> region
    content --> region
    identity --> catalog
    report --> catalog
    report --> media
    report --> identity
    incentive --> report
    incentive --> identity
    auction --> identity
    auction --> incentive
    telegrambot["telegrambot · 运营集成"] --> shared
    telegrambot --> region & catalog & content & media
    telegrambot --> identity & report & incentive & auction
```

| 模块 | 职责 | 允许依赖 |
| --- | --- | --- |
| `shared` | 领域原语、错误契约、时间、Web、JDBC 和安全基础设施 | 无 |
| `region` | 地区与站点配置 | `shared` |
| `catalog` | 车库档案与检索 | `shared`、`region` |
| `content` | 公告、FAQ、通知条与娱乐内容 | `shared`、`region` |
| `media` | 媒体资产及访问级别 | `shared` |
| `identity` | 账号、会话、Telegram 绑定、收藏与邀请 | `shared`、`catalog`（根包只读契约） |
| `report` | 公开报告与人工审核 | `shared`、`catalog`、`media`、`identity` |
| `incentive` | 积分账本、信誉、徽章、任务活动与排行 | `shared`、`report`、`identity` |
| `auction` | 积分竞拍 | `shared`、`identity`、`incentive` |
| `telegrambot` | 第十个模块，负责私聊运营、群发言同步、事件通知、健康告警及交互状态 | 单向消费开放模块 `shared` 和八个业务模块根包的公开端口、事件及 `api` 命名接口，其他模块对它零依赖 |

`shared` 是开放模块，供业务模块使用公共原语和基础设施。八个业务模块和 Telegram Bot 集成模块均为封闭模块，禁止反向依赖、循环依赖和引用其他业务模块的内部包。跨模块读取经对方根包的门面或命名接口进行。使用 `@NamedInterface("api")` 或 `@NamedInterface("events")` 时，在调用方白名单中声明所需的 `模块 :: api` 或 `模块 :: events`。`ModularityTests` 校验全部十个模块均被发现，调用 `ApplicationModules.verify()`，用 ArchUnit 分别验证 `shared`、`telegrambot` 内部各子包无环，并通过 `Documenter` 生成 `target/spring-modulith-docs`。 [Spring Modulith 模块边界](https://docs.spring.io/spring-modulith/reference/fundamentals.html)

## 业务模块分层

下表对八个业务模块均适用。新 Java 包在自身的 `package-info.java` 标注 `@NullMarked`，可空的参数和返回值使用 `@Nullable`。

| 包 | 职责 |
| --- | --- |
| `<module>` 或命名接口 | 公开事件、跨模块端口与只读契约 DTO |
| `<module>.domain` | 聚合根、实体、值对象、领域服务和仓储接口。领域模型独立于 Web |
| `<module>.application` | Command/Query Service、用例编排、事务边界和 `@ApplicationModuleListener` |
| `<module>.infrastructure` | Spring Data JDBC 仓储实现、`JdbcClient` 读模型与外部适配器 |
| `<module>.web` | `/api/v1/…` REST Controller、请求和响应 DTO 及映射 |

## Spring Data JDBC

- 以聚合根为持久化和并发控制边界。聚合之间通过 `AggregateReference<T, ID>` 或强类型 ID 关联，禁止直接持有其他聚合的对象。
- 聚合根使用 `@Version` 做乐观锁。对于预分配 ID，使用可空版本字段区分新建与已有实例，或者使用 `Persistable.isNew()` 明确状态。将写冲突交给应用层决定如何响应。
- 应用服务在事务中调用聚合行为并保存。聚合使用 `AbstractAggregateRoot` 或 `@DomainEvents` 发布领域事件。
- 复杂筛选、分页、搜索走 CQRS-lite。写路径使用 Spring Data JDBC 聚合仓储，读路径通过 `JdbcClient` 参数化查询返回投影 DTO。偏移分页从零计数，默认页长 20，单页最多 100 条，偏移上限为 10,000。
- `shared.time.TimeConfig` 提供统一 UTC `Clock`。`shared.jdbc.JdbcAuditingConfig` 使用该时钟和 `CurrentUserResolver` 配置 JDBC 审计，审计人使用已认证主体的标识，匿名和无明确提交人的后台操作使用 `system`。`shared.jdbc.JdbcConversionConfig` 注册 `JdbcCustomConversions`，独立转换器位于 `shared.jdbc.converter`，已有 `CityCode` 的双向转换。 [Spring Data JDBC 映射](https://docs.spring.io/spring-data/relational/reference/jdbc/mapping.html)

## 事件发布与幂等

- 跨模块通信优先发布公开事件，由应用层的 `@ApplicationModuleListener` 处理。事件提供稳定的 `eventId` 和 UTC `occurredAt`。事件契约只携带消费者所需的数据。
- Flyway 的 V1 迁移建立 Spring Modulith 2.2 的 PostgreSQL v2 事件发布表。应用关闭 Modulith JDBC 自动建表，并在启动时重新发布未完成的事件。
- 监听器按至少一次交付设计。用事件 ID 和消费者标识作为幂等键，将去重记录与业务写入放在同一事务中。外部调用使用对端支持的幂等键，并为重试保留可追踪状态。
- 监听器独立处理重放。需要顺序约束时，用业务版本或状态转换守卫处理重复和乱序。事件完成记录的保留和清理策略随业务上线制定。 [Spring Modulith 事件发布](https://docs.spring.io/spring-modulith/reference/events.html)

## Web 与安全

- `shared.web.city` 管理城市上下文，依次使用 `X-City-Code`、配置的请求域名映射、`app.default-city`。域名统一按小写处理并移除末尾点号，应用默认设置 `server.request.header.forwarded.strategy=none`，禁用代理转发头解析，选择 `web-server` 启用 Tomcat 解析时须将内部代理收窄到受信任的入口地址。显式传入格式错误的城市代码返回 HTTP 400。城市值作用于当前 Servlet 分派线程，异步任务显式传递所需城市，异步重新分派由过滤器重新绑定。城市代码属于路由输入，服务端仍须独立校验跨地区访问权限。
- `shared.web.trace.RequestIdFilter` 在城市及安全过滤器之前建立服务端 UUID，异步重新分派复用同一标识。API 错误由 `shared.web.problem` 统一输出 `application/problem+json` 和 RFC 9457。扩展字段包括 `code`、UTC `timestamp`、`traceId` 和 `fieldErrors`。响应头 `X-Request-Id` 与 `traceId` 一致，`instance` 使用 `urn:uuid:<traceId>`。内部异常细节保留在服务端日志，领域状态冲突通过 `ConflictException` 返回 HTTP 409。公开探针及其响应 DTO 位于 `shared.web.probe`。
- `shared.security.SecurityConfig` 集中定义路由和方法级安全。公开接口为 `/api/v1/public/**`、`/actuator/health/**` 和 `/actuator/info`。Swagger UI 和 OpenAPI 文档仅在满足 `dev & !prod` 时放行。管理接口需要 `ROLE_ADMIN`，审核接口需要 `ROLE_REVIEWER` 或 `ROLE_ADMIN`，除下述独立 Webhook 外，其余 `/api/v1/**` 需要认证。角色名及权限字符串由 `ActorRole` 统一维护。
- 采用 `STATELESS` 安全策略，每次请求独立验证身份。保留浏览器 CSRF 防护，使用 Spring Security 的 `csrf.spa()` 配置 `CookieCsrfTokenRepository.withHttpOnlyFalse()` 和 SPA 请求处理器。客户端通过安全的 GET 请求（例如公开探针）获取 `XSRF-TOKEN` Cookie，提交 POST、PUT、PATCH、DELETE 等请求时将 Cookie 值同时放入 `X-XSRF-TOKEN` 请求头。Cookie 方式保存 CSRF Token，无需创建 HttpSession。CSRF Token 仅用于跨站请求校验。
- `identity` 通过 `RequestAuthenticator` 将不透明 Cookie 对应的有效会话转换成 Spring Security 主体，使用稳定的账号 UUID 和当前角色。缺失、过期、已吊销或停用账号的会话返回空，让公开入口可以继续浏览或重新登录。受保护的资源统一由过滤链返回 401。
- 每次访问在服务端检查角色、资源归属、地区和审核授权。公开及匿名投影执行字段白名单，剥离账号标识、联系方式和审核信息。会员内容需要有效登录。
- `PRIVATE_REVIEW_EVIDENCE` 使用独立的私有存储边界和严格的对象级鉴权。下载前验证当前审核权限，敏感凭证、会话密钥和访问令牌不进入公开响应、事件载荷或服务端日志。

## Telegram Bot 运营集成

`telegrambot` 是第十个模块，也是独立的运营入口。它只向外消费 `shared` 的通用能力和八个业务模块的公开契约。其他模块无需感知 Telegram。处理器不得访问其他业务模块的内部服务、仓储或表，运维统计和事件重投复用 `shared.system`。`ModularityTests` 同时校验十个模块、Bot 白名单、无环依赖与文档生成。

### 接收模式和部署

总开关默认关闭。两种模式启用后都要求非空出站 Token。Bot 收发凭据与登录组件 `app.identity.telegram` 分开配置。一个 Bot 同时只用一种接收方式。

| 模式 | 入口与处理 |
| --- | --- |
| `webhook`（默认） | 部署方注册 HTTPS 入口 `POST /api/v1/integrations/telegram/webhook`，`secret_token` 与 `TELEGRAM_BOT_WEBHOOK_SECRET_TOKEN` 使用同一独立随机值。先校验唯一的 `X-Telegram-Bot-Api-Secret-Token`，再读取 JSON，超过 1 MiB 返回 413，同步分发成功返回 200。[Webhook 协议](https://core.telegram.org/bots/api#setwebhook) |
| `polling`（Long Polling） | 先从 Telegram 移除 Webhook，每个 Bot 只运行一个轮询实例。虚拟线程顺序处理 `message` 和 `callback_query`。`BotPollingCursorRepository` 按非敏感别名保存已成功分发的更新号，同一代内单调推进，重启从上一条加一继续。连续六天未推进后，从最早未确认的更新恢复，以适应 Telegram 空闲一周后可能重新选择更新编号的行为。失败时中断该批，按配置退避和服务端限流等待时间中的较大值重试。[长轮询协议](https://core.telegram.org/bots/api#getupdates) |

无状态安全链只豁免 Webhook 的精确 POST 路径，忽略浏览器 Cookie、CSRF 和城市头。其他浏览器请求仍执行原有认证和 CSRF 校验。此入口从前端 OpenAPI 快照中排除。关闭、轮询模式或服务端密钥格式无效时返回 404，密钥头缺少、重复或不匹配时返回 403，认证成功后更新格式错误返回 400。错误遵循 RFC 9457。配置对象的 `toString()` 隐去密钥，代理与监控也应屏蔽入站密钥头和含 Bot Token 的出站路径。

### 运营端口与事件

依赖白名单对每个业务模块分别声明根包和 `模块 :: api`。根包的 `TelegramOperatorLookup`、`PublicListingLookup` 和 `ListingReferenceLookup` 等只提供所需的身份或档案引用。

| 模块 | `api` 运营端口 | 订阅的根包事件 |
| --- | --- | --- |
| `identity` | `IdentityOpsPort` | — |
| `region` | `RegionOpsPort` | — |
| `catalog` | `CatalogOpsPort` | `ListingPendingReviewEvent` |
| `report` | `ReportOpsPort` | `ReportSubmittedEvent` |
| `content` | `ContentOpsPort`、`AnnouncementBroadcastLookup` | `AnnouncementPublishedEvent` |
| `media` | `MediaOpsPort` | — |
| `incentive` | `IncentiveOpsPort`、`SpeechIntake`、`SpeechDaySource` | — |
| `auction` | `AuctionOpsPort`、`AuctionBroadcastLookup` | `AuctionActivatedEvent`、`AuctionSettledEvent` |

### 私聊权限、指令与菜单

`TelegramUpdateDispatcher` 只让发送者本人的私聊和该私聊内的按钮进入管理流程。每次命令、回复和点击均通过 `TelegramOperatorLookup` 重新读取绑定、ACTIVE 状态及站内角色。`BotSecurityContextRunner` 让原用例和审计通过 `CurrentUserResolver` 取得实际站内主体，使用独立请求号，结束后恢复上层安全上下文和日志字段。业务用例仍会独立授权。

审核城市取自已启用站点。ADMIN 可访问全部启用站点，REVIEWER 仅可访问当前分城与启用站点的交集。`ReviewCityAuthorizer` 逐次检查授权，确认时继续校验对象归属和原城市。无授权时不会放宽查询范围。`/start` 打开运营首页。管理员看到审核中心、档案与专区、内容运营、会员与积分、竞拍与日榜、系统运维六个入口，审核员仅有授权范围内的审核工作台及身份、统计入口。`/help` 按角色展示命令速查。按钮可直接打开列表，或按步骤引导填写查询条件、金额和理由。

| 可见角色 | 指令 | 用途 |
| --- | --- | --- |
| ADMIN、REVIEWER | `/start`、`/help`、`/whoami`、`/stats [cityCode]`、`/cancel` | 菜单、身份和授权范围、统计、退出当前对话。审核员统计仅含授权城市待审量 |
| ADMIN、REVIEWER | `/review [cityCode]`、`/report <UUID>`、`/listing_review <UUID>` | 城市工作台、待审队列、报告驳回或撤销合规、撤销档案核验 |
| ADMIN | `/listing <编号或关键词>`、`/avail <cityCode> <displayCode> <状态>`、`/collections [cityCode]` | 档案检索及上下架、营业状态、专区上下架。状态为 `open`、`resting` 或 `unknown` |
| ADMIN | `/notices [cityCode]`、`/announcements [cityCode]`、`/entertainments [cityCode]`、`/report_pin <UUID>` | 通知启停、公告发布和置顶、娱乐文章发布和精选、合规报告置顶 |
| ADMIN | `/user <用户名、UUID 或 Telegram ID>`、`/account <用户名或 UUID>` | 会员治理、核对积分与信誉、最近五条积分流水 |
| ADMIN | `/adjust <用户名或 UUID> <账本> <方向> <金额>`、`/rank [YYYY-MM-DD]` | 账本为 `points` 或 `rep`，方向为 `+` 或 `-`，金额为正整数。UTC 日榜与历史补结 |
| ADMIN | `/auctions [状态]`、`/auction <UUID>` | 场次列表与详情、上架、到期手结、紧急取消并退款 |
| ADMIN | `/ops` | 事件健康、单条及全部失败重投、媒体任务重试和过期或孤立凭证分批清理 |

八个 `BotCommandHandler` 作为独立 Spring Bean 注册。`commands()` 按小写命令名匹配，`callbackActions()` 和 `conversationSteps()` 区分大小写。同类路由重复或占用分发器保留的 `/cancel` 会阻止启动。`/start` 与 `/cancel` 优先退出当前对话，前者同时打开首页。有效且属于当前操作者的只读导航也可退出输入。其余命令在输入或待确认期间交给当前步骤处理，误发的斜线命令不能作为理由。退出后原确认卡失效，已提交的操作仍然保留。

`/avail` 按城市和当前展示编号精确定位，编号区分大小写，历史别名、前缀和花名不参与写入定位。检索列表仍提供模糊浏览。专区刷新使用原城市和专区 UUID，报告置顶刷新仅重新核对原城授权、合规状态与当前版本。写入发生 409 时，先回滚并提交拒绝收据，再重新签发只读导航。刷新不能携带旧理由、写入目标状态或预期版本。

`/ops` 的事件统计与异常列表共用一次取时。数据库先筛选失败或最近一次投递超过五分钟仍在等待的发布，再按发布时间和 UUID 升序返回前五条。过期凭证和孤立凭证可能重叠，头图分开显示两个待销毁队列。运维理由步骤保存动作和目标快照，回复按原 `step_id` 推进，只有用户可点击的确认卡需要新的一次性令牌。升级前只含内部令牌、仍在等待理由的运维步骤须重新发起。已经签发的确认卡沿用原有核验规则。

卡片在事务提交后绘制和发送。照片可原地换图或只编辑配文，文字切换到照片时会新发。取数、绘图失败或 Telegram 明确返回 400 时可降级为文字。限流期间不补发，上传结果未知时只提示核对，避免重复卡片。普通正文加标签、转义后超过 4096 个码点时，保留原文和键盘并关闭格式解析。

### 合规边界与交互状态

- 人物档案和报告须在 Web 工作台人工核验内容合法性与发布授权。聊天中没有 `verify`、`approve` 或密码重置入口。审核摘要仅含必要的只读字段，凭证仅展示数量。禁止发送 `PRIVATE_REVIEW_EVIDENCE` 和 `MEMBER_ONLY` 的媒体字节、对象键、预览或下载路径。公开频道不发送管理链接、账号信息或审核摘要。
- 控制台基址指向应用根，可保留部署子目录。`ConsoleLinkBuilder` 按段编码路径，未配置基址时省略链接。审核详情为 `/review/reports/{id}` 和 `/review/listings/{id}`。管理端使用 `/admin/dashboard`、`/admin/listings/{id}`、`/admin/users/{id}`、`/admin/incentives/accounts/{id}`、`/admin/auctions/{id}`、`/admin/content/announcements/{id}` 和 `/admin/content/entertainments/{id}`。告警分别指向 `/admin/ops/events`、`/admin/ops/media`、`/admin/incentives/rankings` 和 `/admin/auctions`。打开页面仍需有效的站内登录与授权。
- Flyway V21 建立五张基础状态表，V22 增加更新收据、步骤版本、群消息去重、告警代次和持久投递。`BotCallbackRepository` 只将随机 `cb:<token>` 交给按钮，业务参数、`expectedVersion` 和可选的 `idempotencyKey` 保存在服务端。PostgreSQL 按 Telegram 标识、站内 UUID、有效期和未消费状态原子认领，过期、重复、换绑及越权点击均不能执行。`BotConversationRepository` 按同一双重身份读写，每位用户最多一个活跃步骤。到期瞬间即失效。[按钮协议](https://core.telegram.org/bots/api#inlinekeyboardbutton)
- 档案下架、审核驳回与紧急撤销、账号治理、调账、日榜补结、竞拍变更、运维重投、重试与清理均须先提供按 Unicode 码点计数的 1–500 字非空白理由，再点确认。拒绝疑似凭据、联系方式和链接。禁止管理员自停用、自吊销全部会话和自解绑 Telegram。写入使用首次核对的版本，409 后只能刷新或重新查询，禁止自动改用新版本重放。公开档案引用缺少版本时，须先从 Web 后台核对并提供版本。
- 调账、账号治理、档案下架、日榜补结、竞拍和运维操作每轮生成独立确认标识。签发与步骤推进同事务提交，点击后在私聊锁内逐一核对标识、动作、业务参数、原版本和幂等键。按钮与对话任一到期即不可执行。旧卡不能清除新步骤，升级前未关联确认步骤的卡片须重新发起。审核决定沿用各自的确认标识与城市复核。旧版已选中停用预设的驳回卡须重新发起。旧步骤只保存文字，因此与该预设完全同文的旧自填理由也须重新确认。其他自填理由与历史审核结论不变。
- 核账和调账按完整 UUID 或与登录唯一索引相同的 `lower(username)` 等值条件定位，支持停用账号。昵称、邀请码和外部标识只用于会员浏览。核账在一条 SQL 中读取双账余额及最近五笔积分流水，未开户的会员显示零余额和空流水。
- 调账使用 `AccountAdjustmentCommand`。以站内操作者、Telegram 标识和本次消息编号派生固定业务键。命令模式取 `/adjust` 消息编号，会员卡引导模式取输入金额的消息编号。同一理由步骤重投沿用原键，从同一会员卡再次输入金额会产生新键。签发确认卡时受唯一键约束，点击时原样提交给激励账本。同键同义重试返回原分录。会话全量吊销按当前账号锁执行，日结按 UTC 统计日去重。

私聊在同一 Telegram 用户的 PostgreSQL 事务锁内再次核对站内主体与角色，按 Bot 别名和更新号登记收据。普通写入（含单个媒体任务重试）、回调认领、更新收据和审计共用事务。重复的营业状态快捷指令可核对原写入版本，首次到达但早于同一私聊同一档案已提交指令的消息也会被拒绝。输入步骤按 `step_id`、双身份和有效期推进，发送失败时只补偿仍匹配的提示步骤。业务冲突结束本次操作，暂时性存储错误允许原更新重试。远程回复在数据库提交并释放锁后发送。审核摘要按授权城市和 UUID 直接查询，报告提交时间来自详情，私聊沿用已提交读隔离级别。会员检索与竞拍列表各用一条 SQL 读取总数和当前页，竞拍出价笔数和去重持仓人数也取自这一快照。

### 群发言、通知和巡检

1. **发言同步**由 `BotSpeechCounterRepository` 维护计数与收据，只采集白名单群内真人的非空普通文本，不保留正文。按接收时刻归入 UTC 日期，群内编号的认领和计数共用事务。`SpeechIntake` 使用统计日共享锁。同一统计日和来源串行解析绑定，以递增的累计数为版本。换绑后再次同步时，原来源归属的移除和新快照写入同事务完成，延迟提交的低计数不会覆盖本来源已知的高计数。人工导入与不同来源保持严格时间排序。只有已写入或已覆盖的快照推进 `synced_count`。未绑定、较旧和已关闭三类结果分别返回，不能伪造成功进度。
2. **日结收尾**由激励模块在日期排他锁内调用公开的 `SpeechDaySource`。自动日结、人工补结均以结算时的有效绑定为准。每页复核 500 个来源，包括已确认且没有增量的来源。身份模块在事务中锁定匹配的绑定行。失效的来源归属在批写前移除，原会员另绑后不保留旧来源的成绩。人工采样的 `counter_source` 为空，按会员归属保留，较新或同一时刻的人工读数不会被 Bot 覆盖。同步、归档、发奖和关账一起提交或回滚。重启后从尚未归档的日期发现漏结日，已关闭的日期只归档。即使关闭采集开关，已持久化的未结发言仍参与收尾。V26 清理未结日的失效归属并约束同日来源唯一，历史已关账的重复行标记为 `legacy_counter_duplicate` 后豁免新索引，原始计数、冻结名次和积分分录均保留。
3. **事件通知**由聚合登记，仓储通过 `@DomainEvents` 在保存事务发布。`@ApplicationModuleListener` 提交后在独立事务内按事件类型和标识去重，并为每个接收人写入一条任务。报告和档案提醒只私聊仍具同城权限的审核员或管理员。入队时展开收件人列表，发送前按单个 Telegram 标识和可选城市用 `EXISTS` 重新核对有效绑定、账号状态与角色，分城提醒另核对城市启用状态。投稿事件不含署名选择与游客标志，交割事件仅按成交积分判定是否成交，不携带中标账号。旧事件多出的字段在重投时忽略，仍按原事件标识去重。交割摘要仅发管理员。公开频道可播报公告、竞拍上架及不含中标人的交割结果。V27 在上架任务中记录场次标识。发送前由竞拍模块核验状态仍为 ACTIVE 且未到实际截止点，允许提前预告和延时场次。已取消、交割、缺失、到期或升级前没有场次标识的上架卡片均跳过。公告每次发布生成新的 `publication_id`，到期或重试时重新核对生效时间、站点、发布状态和原批次。撤稿、改期、回到草稿都会使旧批次失效，调整置顶顺序不影响预约。
4. **健康巡检**通过 `BotAlertStateRepository` 管理告警租约和代次。复核活跃管理员后汇总事件失败或停滞、媒体任务失败、历史日榜积压和到期竞拍五项计数。领取 45 秒租约，逐个目标发送前续租。首次成功才开始完整冷却，空名单和失败至少等待 30 秒再补投，跳过本轮已成功的管理员。先读取包含已恢复状态的代次，再采样。首次认领只允许插入。随后认领与恢复均核对采样前的代次，成功时更换代次。竞争落败的实例放弃旧样本，下一轮重新采样。任一统计失败均保留原故障。

### 投递状态与清理

- 发送、巡检与小时同步使用固定频率触发，各自限制单实例同时只有一轮运行。默认虚拟线程调度器将这些任务与固定延迟的竞拍、媒体及数据传输扫描隔离。普通请求连接超时 5 秒、读取超时 8 秒，长轮询读取超时为等待时长加 10 秒。429 只保留错误码和 `retry_after`，当前客户端共享等待截止时刻。
- `telegram_bot_delivery` 每轮最多领取 50 个到期的 `READY` 任务，使用 `SKIP LOCKED`，网络发送前释放数据库连接。客户端冷却时暂停领取。如果领取后才进入冷却，任务按剩余等待时间顺延并退还本次预占次数。每轮独立的 `claim_id` 阻止旧线程写回结果。成功为 `SENT`，收件人或发布状态不再适用为 `SKIPPED`。实际请求收到 429 或 5xx 时按指数退避和服务端等待时间的较大值重试，最多尝试八次。无法确定对端是否已接收、重试耗尽或 `SENDING` 持续超过五分钟时标为 `REVIEW`。外部服务没有原子交付回执，处理这类记录前应先核对频道或接收情况。
- 运维重投和媒体销毁存在独立提交点，`telegram_bot_update_receipt` 在启动前登记 `RUNNING`。完成后改为 `DONE`，异常时改为 `REVIEW`。进程中断留下的 `RUNNING` 需按 `trace_id` 和已受理的重投批次数对账，再决定剩余工作。其他业务拒绝记录为 `REJECTED`。
- 每 30 秒按表分批清理，每批最多 1,000 行。回调和会话到期即可清除，已完成或拒绝的更新及群消息去重记录保留八天，成功和跳过的通知保留七天，已归档计数保留三十天。长期保留调账及事件去重键，不包含原卡片内容。待核对记录不自动清除。历史已关闭榜单不重算，升级前的未发预约无法从旧进程内存恢复。

### 配置速查

下表配置项统一使用 `app.telegram-bot.` 前缀。默认关闭所有外部投递、采集和巡检。

| 配置项 | 默认值 | 环境变量或约束 |
| --- | --- | --- |
| `enabled`、`mode` | `false`、`webhook` | `TELEGRAM_BOT_ENABLED`、`TELEGRAM_BOT_MODE` |
| `bot-token`、`webhook.secret-token` | 空 | `TELEGRAM_BOT_TOKEN`、`TELEGRAM_BOT_WEBHOOK_SECRET_TOKEN`。入站密钥为 1–256 个英文字母、数字、下划线或连字符 |
| `api-base-url`、`console-base-url` | `https://api.telegram.org`、空 | `TELEGRAM_BOT_API_BASE_URL`、`TELEGRAM_BOT_CONSOLE_BASE_URL`。只接受无凭据、查询和片段的 HTTPS 地址 |
| `banner.enabled`、`banner.font-path` | `true`、空 | `TELEGRAM_BOT_BANNER_ENABLED` 控制私聊头图。关闭时用文字卡保留键盘。`TELEGRAM_BOT_BANNER_FONT_PATH` 指向支持中文的 TTF 或 OTF，省略时探测系统字体 |
| `polling.bot-key` | `default` | `TELEGRAM_BOT_POLLING_BOT_KEY`。游标、群消息、更新收据和发送队列使用同一别名。重启及切换接收模式时沿用，切换 Bot 时更换 |
| `polling.timeout`、`polling.limit`、`polling.retry-delay` | `30s`、100、`5s` | 正整秒等待，每批 1–100 条，退避时长须为正 |
| `interaction.callback-ttl`、`interaction.conversation-ttl` | `15m`、`10m` | 按钮自签发起计时，对话每次保存续期 |
| `speech.enabled`、`speech.group-ids` | `false`、空 | `TELEGRAM_BOT_SPEECH_ENABLED`、`TELEGRAM_BOT_SPEECH_GROUP_IDS`。多个群标识用逗号分隔 |
| `speech.sync-interval`、`speech.batch-size` | `1h`、500 | `TELEGRAM_BOT_SPEECH_SYNC_INTERVAL`、`TELEGRAM_BOT_SPEECH_BATCH_SIZE` |
| `notifications.enabled` | `false` | `TELEGRAM_BOT_NOTIFICATIONS_ENABLED` 控制操作员业务私聊 |
| `notifications.broadcast-channel-id` | 空 | `TELEGRAM_BOT_BROADCAST_CHANNEL_ID` 独立控制频道播报，使用负数标识 |
| `health-alerts.enabled` | `false` | `TELEGRAM_BOT_HEALTH_ALERTS_ENABLED` 独立控制运维巡检 |
| `health-alerts.check-interval`、`health-alerts.cooldown` | `1m`、`30m` | `TELEGRAM_BOT_HEALTH_CHECK_INTERVAL`、`TELEGRAM_BOT_HEALTH_COOLDOWN` |

## 档案与报告合规审核

- 审核人员须结合人物档案、公开报告及相关凭证，确认内容合法且已取得必要的发布授权。任一项无法确认时，不得通过审核或公开发布。
- 档案可在同一授权城市批量核验。审核人员须逐份核对所选版本，再分别确认整批内容合法且已取得发布授权。核验通过只更新合规结论，发布仍由管理员另行提交。报告批准仍须逐条进行。
- 档案与报告的提交、修改、审核通过及公开发布均须执行服务端合规校验。客户端声明仅作为审核材料，公开发布前须确认审核已通过且结论仍有效。涉及主体、内容或授权的修改须重新审核。
- 审核人员按角色及对象权限处理材料，记录可追溯的审核主体、时间和结论。审核结论失效、授权撤回或内容违规时，应停止公开与非必要访问，重新满足合规及审核要求后方可恢复。
- 按必要性最小化收集和保存审核凭证。凭证使用 `PRIVATE_REVIEW_EVIDENCE` 私有存储，读取前校验审核权限、资源归属和地区范围。公开投影只包含经过审核且获准公开的白名单字段，严格剥离身份核验材料、账号标识、联系方式及内部审核信息。

域名映射可通过部署配置提供，键为完整域名，值为城市代码。

```yaml
app:
  default-city: cd
  city-domains:
    cq.example.org: cq
```

## 公开浏览与地区边界

- `RegionQueryPort` 给调用方提供已启用城市和行政区筛选项。档案展示和搜索可以读取已经停用的行政区名称，既有档案继续使用原行政区标识。数据库通过同城复合外键约束档案地址、历史编号和专区手工选入关系。
- `Listing` 聚合拥有公开资料、档位、联系入口、媒体和标签。年龄 `age` 是可选的非负整数，未填时公开详情保留空值。审核时须确认内容合法且已获发布授权，并记录核验人和时间。变更已审资料会触发重新审核，撤销核验会同步下架。公开读模型和 `PublicListingLookup` 统一限制已发布且已核验的档案。
- `listing_contact` 仅保存获准对外展示的渠道名称和 HTTPS 联系入口。私有账号资料及审核凭证归属各自的私有边界。公开详情只提供会员实拍数量，认证端点按档案可见性和媒体级别重新筛选资源。
- 读服务在可重复读事务中取得城市、结果总数、当前页和从属资料。一次响应内的计数与明细来自同一个 PostgreSQL 快照。跨请求的瀑布流采用偏移分页，新增、改价或下架会影响后续请求看到的集合。
- 通知、公告、FAQ 和娱乐文章分别拥有独立的写仓储。通知及公告使用统一 UTC 时钟。公告与娱乐文章的发布时间也是可见性起点。站内档案引用仅保存导航编号，打开目标详情时由车库重新校验可见性。

## 账号、凭证与报告

会员资料写入按会话中的账号 UUID 定位，可修改公开昵称与头像。用户名在注册时确定，供密码登录使用。公开署名读取当前昵称，排行榜和竞拍按既有规则脱敏，匿名报告隐藏作者。Telegram 头像取自该会员绑定时或后续登录时经签名验证的照片；按授权时间更新快照，会员手动选择后才用于站内展示。

会员上传的头像保存在 PostgreSQL。服务端限制原图字节数、边长和像素，按 JPEG 拍摄方向校正像素后仅保存最长边 256 像素的 PNG，清除原图元数据。每次替换都在同一事务中更新账号资料与图片，公开地址使用本次生成的 UUID。读接口仅返回有效账号当前的图片并发送 `Cache-Control: no-store`，共享作者投影同时支持现有 HTTPS 头像和该同源图片路径。

- `identity → catalog` 用于校验收藏目标及批量读取公开卡片。调用方只引用 `catalog` 根包。车库经 `region` 的公开端口批量核对地名与城市启用状态。收藏总数、当前页和关联档案卡片均以当前可见性为准。
- 服务端仅保存会话、Telegram 注册回流令牌和凭证认领令牌的 SHA-256 摘要。普通登录失败使用统一的 401 响应。Telegram Login Widget 验证原始字段的 HMAC 和授权时效，再通过唯一约束防重放。注册、绑定及邀请生效共享事务。签名字段与算法见 [Telegram Login Widget](https://core.telegram.org/widgets/login-legacy)。
- 注册 POST 通过 CSRF 后，由 MVC 拦截器按 Servlet 可信来源地址获取进程内配额。到期窗口按首次创建顺序清理，达到地址容量时保留已有计数。取得配额后再解析请求、访问 Turnstile 和开启账号事务。生产默认开启挑战，全球及中国区的前后端入口由同一注册配置决定。代理示例、限流参数及纯内网选项见 [注册部署说明](../README.md#注册保护与代理)。
- 上传审核凭证会登记私有资产、待处理任务及访问审计。存储键由服务端生成。报告提交与凭证归属绑定共享数据库事务，绑定须核对访问级别、城市、上传者及一次性认领令牌。审核元数据读取还须匹配报告归属和审核授权，拒绝访问的审计记录独立提交。
- 报告聚合的初始状态为待审。年龄段 `ageBracket` 沿用选填单行描述的校验规则，最多 80 个 Unicode 码点，空白按未填写处理。单行描述拒绝嵌入的控制字符及 U+2028、U+2029 分隔符。表单字典 `ageBrackets` 仅提供回填建议。审核通过前须确认内容合法且已获发布授权，并单独记录凭证核验结果。公开列表与详情要求报告和档案同时公开且合规。匿名及游客的公开投影剥离作者字段，实名展示仅使用公开昵称与头像，驳回原因限作者本人及授权审核用例。
- 报告审核和私有凭证读取共用服务端城市授权。管理员通过账号分城接口授予或撤回审核范围。管理员可跨城处理，读取具体对象时仍按城市及报告标识收窄范围。
- 邀请首次生效及报告首次通过分别发布 `ReferralQualifiedEvent` 和 `ReportApprovedEvent`。Spring Modulith 在生产者事务内登记投递记录，提交后交由 `incentive` 的异步监听器发奖。身份与审核的持久化测试使用实际订阅者验证发布与业务写入的事务边界。

## 会员激励与积分竞拍

### 奖励入账与徽章

`incentive` 按会员锁定账户，分别向 `points_ledger` 和 `reputation_event` 追加分录，再以聚合版本更新余额。流水记录增减额、变动后余额、发生时间和业务幂等键。两本流水共用全局幂等键登记表 `incentive_journal_key`。只有成功插入的分录才登记键，数据库拒绝修改或删除已有分录。首次读取无账户会员时返回零余额。汇总中的总积分等于可用加冻结，徽章页与头部进度共用徽章字典，初始信誉阈值为 0、5、50、100，满级时 `nextBadge` 为空。

| 业务事实 | 默认积分 | 默认信誉 | 入账条件 |
| --- | ---: | ---: | --- |
| 邀请生效 | 100 | 0 | 归属邀请人，每个邀请关系一次 |
| 报告通过 | 200 + 信誉加成 | 0 | 作者有站内账号，每篇一次 |
| 报告凭证通过核验 | 0 | 1 | 审核员确认私有体验证明有效 |
| 获准实拍奖励 | 200 | 0 | 审核员单独确认符合素材奖励条件 |
| 信誉里程碑 | 门槛值 × 100 | 0 | 首次跨过 10、20…100 各档，历史余额不触发追溯重算 |

基础分按记账前的信誉每点加成 2%，最高 100%，四舍五入取整。凭证核验与授权素材奖励是两个独立事实。`app.incentive.rewards` 支持配置 `referral-points`、`report-base-points`、`authorized-media-points`、`verified-report-reputation`。授权素材奖励取自审核决定中的显式布尔字段。

事件消费者在同一事务内认领事件与业务事实、锁定账户并写入流水。重复投递沿用原有幂等记录。邀请收益页面使用已提交的 `REFERRAL_REWARD` 流水合计。

个人任务的进度由服务端累计观测值驱动。领取时锁定任务规则和本人进度，以当前目标核验资格并提交两本流水。未完成返回 400，重复领取返回 409。活动列表和详情均使用已发布且位于 UTC 半开区间 `[starts_at, ends_at)` 的记录。

### 小时统计与日榜

可信的同步方调用 `SpeechRankingService.syncHourly(statDate, userId, messageCount, sampledAt)` 提交累计数。服务经 `UserProfileLookup` 校验有效账号和 Telegram 绑定，较旧或重复的采样不会覆盖新值。同一日期的不同会员使用共享日期锁并行同步。结算调用 `settleDailyRanking(statDate)`，限已结束的 UTC 自然日。结算持有日期级排他事务锁，重新核验参榜资格，按发言数降序、UUID 升序排定唯一名次。第一至三名依次获得 100、80、65 积分，第 4–10 名 50，第 11–50 名 25，第 51–100 名 15，其余有发言的参榜者 5。可用 `app.incentive.ranking.rewards` 配置「名次上界 → 积分」映射。

榜单、`speech-rank:<日期>:<会员>` 流水与整日完成标记同事务提交。空榜也会关闭，迟到的小时数据无法改写已结算成绩。会员七日窗口按 UTC 日期倒序填满七项，今日显示实时名次与 `UNSETTLED`，历史日期以日结标志判断是否已结算，已关闭日显示已到账奖励，缺席时名次为空。大厅优先展示当天统计，尚无数据时回退至最近统计日。展示名仅保留首个 Unicode 字符与 `***`，头像来自身份公开白名单。

### 竞拍与到期结算

`auction` 通过 `UserProfileLookup` 核验绑定，通过 `PointsAccountPort` 核验信誉并操作担保积分。`ACTIVE` 场次在 `[starts_at, effective_ends_at)` 接受出价。应用先锁场次，再读取 UTC 时钟核验截止点，以场内个人冻结额计算差额，并在同一事务内冻结余额、登记出价、更新个人持仓和最高价。领先者可以继续加价，仍须达到当前最高价加最小步长。默认起拍 200、步长 100。

距离实际截止点恰好 60 秒时进入默认延时窗，有效出价延长 30 秒，累计最多 300 秒。最后一次延时按剩余额度截断。截止瞬间拒绝新出价，尚待结算的到期场次已归入大厅 `ENDED`。

`AuctionSettlementService.settle(auctionId)` 重新锁定场次。到期后按 UUID 顺序处理所有持仓，以 `auction-win:<场次>:<会员>` 核销中标者的冻结积分，以 `auction-refund:<场次>:<会员>` 全额退回其余担保。中标资格按场次唯一，资金分录、资格、持仓终态与场次关闭一并提交。空场正常关闭，重复执行安全返回。

| 定时任务开关 | 开启后的执行方式 |
| --- | --- |
| `app.incentive.ranking.scheduler-enabled=true` | UTC 每天 00:05 结算前一日，同时补结已有统计的历史日 |
| `app.auction.settlement.scheduler-enabled=true` | 默认每 30 秒扫描到期场次，间隔可用 `app.auction.settlement.scan-delay` 调整 |

生产 Profile 显式启用两个开关，开发及测试默认关闭。测试通过注入的时钟直接驱动结算。会员查询与出价、任务领取沿用现有会话与 SPA CSRF 机制，账户归属始终取自当前认证主体。

### 会员 API

| 方法 | 路径 | 返回内容 |
| --- | --- | --- |
| GET | `/api/v1/me/incentives/summary` | 双余额、信誉与下一枚徽章进度 |
| GET | `/api/v1/me/incentives/badges` | 启用徽章与本人解锁状态 |
| GET | `/api/v1/me/incentives/points-ledger` | 本人积分流水分页 |
| GET | `/api/v1/me/incentives/referral-rewards` | 本人邀请流水已入账总额 |
| GET | `/api/v1/me/incentives/ranking-rewards` | 日榜实际生效的有序积分分档 |
| GET | `/api/v1/me/incentives/weekly-ranking` | 含今天的近七日成绩 |
| GET | `/api/v1/me/incentives/leaderboard` | 前十、榜单日期、本人绑定状态与名次 |
| GET | `/api/v1/me/incentives/activities` | 有效活动分页 |
| GET | `/api/v1/me/incentives/activities/{activityId}` | 有效活动详情 |
| GET | `/api/v1/me/incentives/tasks` | 启用任务与本人进度 |
| POST | `/api/v1/me/incentives/tasks/{taskId}/claim` | 领取成功返回 200 和已领取任务 |
| GET | `/api/v1/auctions` | 大厅分页，支持 ACTIVE（默认）、ENDED、ALL |
| GET | `/api/v1/auctions/{auctionId}` | 场次、出价榜、本人资格与结算结果 |
| GET | `/api/v1/auctions/{auctionId}/bids` | 按出价金额游标分页的场内明细 |
| POST | `/api/v1/auctions/{auctionId}/bids` | 返回 201 和本次冻结差额、实际延时及最新截止时间 |
| GET | `/api/v1/me/auctions` | 本人参拍记录，支持 ALL（默认）、BIDDING、WON、LOST |

### 公开展示与管理输入

档案按授权展示身高、体重、罩杯及认证日期。会员实拍通过受保护的文件接口读取。收藏按城市和档案建立复合外键，计数与分页均使用公开可见性投影。报告凭证与报告归属之间也有复合外键，预览仅向授权审核员开放，文件到期后由后台销毁。

管理端创建或整包修订 FAQ 时必须显式提交 `category` 和 `keywords`。没有分类时传空字符串，没有关键词时传空数组。缺少字段或显式传 null 返回 400。

## 地区、档案与内容管理

### 城市范围与版本

管理端沿用会话 Cookie 与 SPA CSRF。管理员在地区、车库和 CMS 列表中使用显式查询参数 `cityCode`，省略时查询全站。创建站点、档案、专区及分城稿件时，城市由路径或请求体指定。全站内容以空城市表示。管理端过滤器跳过城市头解析，因此浏览器上一次访问 C 端时留下的 `X-City-Code` 无法改变写入目标。针对既有资源的快捷操作由路径中的唯一标识定位，审计城市取自该对象。档案快捷操作可同时提交显式城市，查询参数和请求体同时提供时须一致，否则返回 400。指定的城市与对象归属不符时返回 404。专区发布与报告置顶也可在请求体中声明目标城市。

审核端通过城市上下文选择工作站点。每次访问队列、数量、详情、决策或文件时，`ReviewCityAuthorizer` 根据当前角色与已启用站点判断权限。管理员的范围是所有启用站点。审核员的范围为 `ReviewerCityGrantLookup` 返回的账号分城与启用站点的交集。无城市授权返回 403，已获准进入站点但对象或媒体不属于该范围返回 404。地区模块实现共享的站点目录端口，授权决策经同一套策略服务于档案、报告及私有审核凭证。

列表、详情及新写入结果提供 `version`。客户端更新、删除或转换状态时提交 `expectedVersion`。预检过时或仓储保存时遇到并发更新均返回 409 `CONFLICT`。创建请求可省略版本或传零，重复唯一键由数据库拒绝。报告的通过、驳回和撤销均须回传审核时读取的版本。缺少版本、显式传 null 或版本为负返回 400。

### 逐项提交的批量操作

车库、地区、内容运营、报告置顶和审核工作台共用开放包 `shared.batch`。下表路径相对 `/api/v1`，均使用 POST、会话 Cookie 和 SPA CSRF。更新和删除的 JSON 正文包含 1–100 个 `items`，每项提供 UUID 类型的 `id`（城市使用字符串 `code`）和已读的非负整数 `expectedVersion`。创建批次使用 1–50 个带编码的条目。空列表、空项、超量、无效版本或批内重复标识使整批返回 400，所有目标均未写入。

| 路径 | 与所有目标共用的正文字段 |
| --- | --- |
| `/admin/listings/batch-publish` | 可选 `cityCode`。每份档案均须已通过合规核验 |
| `/admin/listings/batch-unpublish` | 必填 `reason`，可选 `cityCode`。保留核验结论 |
| `/admin/listings/batch-availability` | 必填 `availabilityStatus`（`OPEN`、`RESTING`、`UNKNOWN`），可选 `cityCode` |
| `/admin/listings/batch-delete` | 必填 `reason`，可选 `cityCode`。档案须为草稿或已下架且没有体验报告引用 |
| `/admin/collections/batch-publish`、`/admin/collections/batch-unpublish` | 可选 `cityCode` |
| `/admin/collections/batch-delete` | 必填 `reason`，可选 `cityCode`。仅允许删除草稿和已下架专区 |
| `/admin/tags/batch-create` | 必填 `groupId`。每项含 `code`、`name`，可附 `description`、`quickFilter`、`enabled` |
| `/admin/tags/batch-status` | `enabled` 与 `quickFilter` 至少指定一个布尔值，未指定的标志保留各标签原值 |
| `/admin/tags/batch-delete` | 必填 `reason`。若标签已被引用，该项的冲突明细给出档案与专区的引用数 |
| `/admin/regions/cities/batch-status`、`/admin/regions/cities/batch-delete` | 启停须填 `enabled`，删除须填 `reason`。逐项按 `code` 核对站点 |
| `/admin/regions/cities/{cityCode}/districts/batch-create` | 每项含 `code`、`name`，可附 `enabled` |
| `/admin/regions/cities/{cityCode}/districts/batch-status`、`/admin/regions/cities/{cityCode}/districts/batch-delete` | 启停须填 `enabled`，删除须填 `reason`。逐项按 UUID 核对路径城市归属 |
| `/admin/content/notices/batch-status` | 必填 `enabled`，可选 `cityCode` |
| `/admin/content/notices/batch-delete` | 必填 `reason`，通知须已停用 |
| `/admin/content/announcements/batch-publish` | 可选 `cityCode`、`publishedAt` |
| `/admin/content/announcements/batch-unpublish` | 可选 `cityCode` |
| `/admin/content/announcements/batch-pin` | 必填 `pinned`，可选 `cityCode`。置顶时按输入顺序追加到各自范围的末尾 |
| `/admin/content/announcements/batch-delete` | 必填 `reason`，公告须为草稿或已下架 |
| `/admin/content/entertainments/batch-publish` | 可选 `cityCode`、`publishedAt` |
| `/admin/content/entertainments/batch-unpublish` | 可选 `cityCode` |
| `/admin/content/entertainments/batch-featured` | 必填 `featured`，按文章标识定位 |
| `/admin/content/entertainments/batch-delete` | 必填 `reason`，文章须为草稿或已下架 |
| `/admin/content/faqs/batch-publish`、`/admin/content/faqs/batch-unpublish` | 可选 `cityCode` |
| `/admin/content/faqs/batch-delete` | 必填 `reason`，问答须为草稿或已下架 |
| `/admin/reports/batch-pin` | 必填 `pinned`，可选 `cityCode`。报告须已通过且合规有效 |
| `/review/listings/batch-verify` | 必填 `contentLawful` 和 `publicationAuthorized`。可选 `note` 最多 500 字，空白按未填写处理，随每条成功核验写入审计 |
| `/review/listings/batch-revoke` | 必填 `reason`。每份成功撤销的档案同步下架，并单独记录统一理由 |
| `/review/reports/batch-reject` | 必填 `reason`，仅可驳回当前审核城市的待审报告 |

管理端要求 ADMIN 并忽略 `X-City-Code`。支持 `cityCode` 的操作在显式传值时逐项核对归属。审核端取请求城市上下文，进入批处理前先检查审核授权，无权访问该城直接返回 403。授权通过后，在本城找不到的目标得到单项 `RESOURCE_NOT_FOUND`。档案下架、撤销核验、批量删除与报告驳回的 `reason` 须为 1–500 个字符且含非空白字符。

档案批量核验的任一确认缺失或为 `null` 时返回 400。通过城市授权检查后，任一确认为 `false` 时整批返回 409 `CONFLICT`，不开启单条事务。两项均为 `true` 时逐份复核城市授权、档案归属和版本。版本过期或档案已发布仅使该项返回 `CONFLICT`。成功时合规状态变为 `VERIFIED`，草稿仍为 `DRAFT`。撤销核验后状态为 `REVOKED` 和 `UNPUBLISHED`。

预检通过后，每项通过 `PROPAGATION_REQUIRES_NEW` 同步调用单条应用服务。聚合变更、原有事件及单条审计随该项目提交或回滚。同一 HTTP 请求的成功审计共享响应头 `X-Request-Id` 对应的 `traceId`。某项失败后继续处理后续项。客户端可根据失败明细重新读取目标、核对版本并仅重试仍需操作的项。

批处理完成始终返回 HTTP 200，包括全部目标失败的情况。`BatchOperationResult` 给出 `totalCount`、`succeededCount`、`failedCount` 和按原顺序排列的 `items`。每项含 `id` 及 `SUCCEEDED` 或 `FAILED` 状态。城市操作、标签创建和行政区创建的回执 `id` 使用请求中的 `code`。成功创建或更新返回实际保存的 `version`，删除成功或操作失败时版本为空。失败项提供 `errorCode` 和可公开的 `detail`，例如版本过期或目标仍被引用时为 `CONFLICT`。未知错误使用 `INTERNAL_ERROR`，服务端按追踪标识保留诊断栈。请求级错误沿用 RFC 9457。[OpenAPI 契约](openapi-v1.json)

标签和行政区按所属分组或城市的当前末尾序号依次追加。省略 `enabled` 时默认启用，标签的 `quickFilter` 默认为 `false`，`description` 默认为空串。标签编码和名称均须含非空白字符。全站标签编码或同城行政区编码已被占用时，该项返回 `CONFLICT`。城市和行政区须先停用，并通过原有的关联数据检查后才能删除。档案的实拍原件和缩略图仅在所属档案的删除事务成功提交后清理。

### 同一档案内原子删除会员实拍

`POST /api/v1/admin/listings/{listingId}/real-shots/batch-delete` 要求 ADMIN 会话和 SPA CSRF。正文包含档案的 `expectedVersion` 和 1–50 个非空、互不重复的 UUID `mediaIds`，可附 `cityCode` 核对归属。服务在同一快照校验档案版本与每项媒体归属，允许选择该档案 `MEMBER_ONLY` 媒体的任意非空子集。标识重复或数量越界返回 400，指定城市内找不到档案、混入公开封面、其他档案媒体或不存在的标识返回 404，版本冲突返回 409。

成功时一次性解除所选关联、使核验回到 `PENDING`、撤下已发布的档案，并返回版本推进一次的 `ListingChangeResult`。一条 `LISTING_REAL_SHOTS_REMOVED` 审计保留 `removedMediaIds` 及新版本。提交后清理所选媒体的原件和缩略图，回滚时全部关联和文件保留。

### 展示排序

以下路径相对 `/api/v1/admin`，方法均为 PATCH，要求管理员会话与 SPA CSRF。每次请求在一个事务内保存排序、递增版本并写入一条管理审计。

| 路径 | 排序范围 | 成功响应 |
| --- | --- | --- |
| `/regions/cities/order` | 城市面板，按 `code` 标识站点 | 完整有序的 `AdminCity[]` |
| `/regions/cities/{cityCode}/districts/order` | 路径城市的行政区 | 同城 `AdminDistrict[]` |
| `/tag-groups/order` | 全站标签分组 | 含标签的 `TagGroupAdminView[]` |
| `/tag-groups/{groupId}/tags/order` | 路径分组的标签 | 该组的 `TagAdminView[]` |
| `/collections/order` | 正文中的必填 `cityCode` | 本批专区按展示顺序排列的 `AdminCollectionRow[]` |
| `/listings/{listingId}/real-shots/order` | 档案的全部会员实拍，可附 `cityCode` | `ListingChangeResult` |
| `/content/notices/order` | 正文显式指定的全站或城市通知 | `ContentRevision[]` |
| `/content/faqs/order` | 正文显式指定的全站或城市问答 | `ContentRevision[]` |
| `/content/announcements/pin-order` | 正文显式指定范围内的已置顶公告 | `ContentRevision[]` |
| `/incentives/activities/order` | 全站限时活动 | `IncentiveConfigRevision[]` |
| `/incentives/tasks/order` | 全站任务规则 | `IncentiveConfigRevision[]` |

独立聚合使用非空 `items` 数组，可只提交需要调整的项。每项提供 `id`（城市用 `code`）、非负 `sortOrder` 和非负 `expectedVersion`。公告批量接口也使用 `sortOrder` 指定目标置顶序号。序号可并列，标识重复返回 400。对象或父级不存在、归属越界返回 404。版本过期或批次包含未置顶公告返回 409 `CONFLICT`，整批回滚。版本回执列表与请求项一一对应。审计详情保留 `reorderedCount` 及包含目标、序号和已读版本的 `orders`。

CMS 排序正文必须包含 `cityCode`，显式 `null` 仅匹配全站稿件，城市代码仅匹配该城稿件。通知保留启用状态和时间窗，FAQ 保留发布状态和正文修订时间，公告保留发布状态和发布时间。后台通知与 FAQ 按序号、UUID 升序。公告先显示置顶项，再按置顶序号升序、修改时间和 UUID 降序。活动按序号升序、创建时间和 UUID 降序。

实拍使用档案级 `expectedVersion` 和非空 `orderedMediaIds`。服务端校验它是本档案全部 `MEMBER_ONLY` 素材的无重复排列，按数组下标从零编号，保留原件、缩略图、公开封面及已有发布与核验结论。重复或遗漏返回 400，引用其他档案的素材或公开封面返回 404。审计保存有序媒体标识与数量。

上述资源在新建与整包修订时均可省略展示序号。新建按同一作用域的最大序号加一追加，空列表从零开始。并发自动追加按作用域串行分配。实拍上传在档案版本内计算会员素材的末尾序号。编辑省略排序字段保留原值，标签换组时也沿用原序号。公告新建省略置顶字段时取 `false` 和 `0`，编辑时两个字段可各自省略。单条置顶仍使用 `/{id}/pin`，置顶时省略 `pinOrder` 会追加到同范围已置顶公告末尾，取消置顶时省略则保留序号。

### 审计与私有素材

后台审计使用 `admin_audit_log`。应用服务在业务事务内追加操作者 UUID、当时角色、目标、城市、原因、UTC 时间与服务端请求标识。可使用响应头 `X-Request-Id` 对照审计的 `traceId`。结构化详情按字段校验值域，例如版本、审核标志、UUID 和服务端生成的公开对象键。报告审核决策流水与通用审计在同一事务提交，失败或回滚的操作不会产生成功记录。PostgreSQL 触发器对历史行的 UPDATE 和 DELETE 返回 SQLSTATE `23514`。全站、目标及操作者时间线分别使用独立索引，检索按发生时间和 UUID 倒序分页，时间边界为 `[from, to)`。

会员实拍原件位于 `app.catalog.member-media-root` 下的服务端 UUID 目录。签名检测允许 JPEG、PNG、WebP、GIF 图片和 MP4、WebM 视频，缩略图只接受图片。默认图片上限为 10 MB、视频为 50 MB，应用配置分别为 `app.catalog.member-image-limit` 和 `app.catalog.member-video-limit`。Servlet 单文件及请求总上限可通过 `APP_MULTIPART_MAX_FILE_SIZE` 和 `APP_MEDIA_MAX_REQUEST_SIZE` 调整。上传使用临时文件与原子移动，数据库回滚后清理新文件。删除操作在数据库提交后清理原件和缩略图。

审核员可在发布前预览所属城市档案的会员实拍，响应带 `Cache-Control: no-store`。增删实拍、整包修订及改号均使原核验结论失效。审核员须人工核验内容合法性与发布授权，发布仍需单独提交。营业状态可独立修改。撤销核验立即撤下公开档案，已发布报告则从 C 端公开报告查询中消失。专区手工选入在保存前逐项验证档案的所属城市。

### 管理端受控删除

以下路径相对 `/api/v1/admin`，均使用 DELETE。管理员在 JSON 正文中提交已读的 `expectedVersion`（非负整数）和 `reason`（1–500 字且不得全为空白），成功返回 204。对象缺失或显式城市不匹配返回 404。版本过时、状态不允许或尚有受保护的引用时返回 409，并给出可供运营处理的原因。

| 路径 | 允许删除的条件 |
| --- | --- |
| `/regions/cities/{cityCode}` | 已停用，且无行政区和其他关联业务数据 |
| `/regions/cities/{cityCode}/districts/{districtId}` | 属于路径城市、已停用且无关联档案 |
| `/listings/{listingId}` | 草稿或已下架，且无体验报告。正文可附 `cityCode` |
| `/tag-groups/{groupId}` | 组内已无标签 |
| `/tags/{tagId}` | 档案和专区的标签引用数均为零 |
| `/collections/{collectionId}` | 草稿或已下架。正文可附 `cityCode` |
| `/content/notices/{id}` | 通知已停用 |
| `/content/announcements/{id}`、`/content/entertainments/{id}`、`/content/faqs/{id}` | 草稿或已下架 |
| `/incentives/activities/{id}` | 草稿或已归档 |
| `/incentives/tasks/{id}` | 任务已停用，且无会员进度或领取记录 |
| `/auctions/{auctionId}` | 待开始或已取消，出价次数为零，且无出价、担保持仓和中标资格 |

删除与审计写入共享业务事务。审计保留操作者、理由、对象标识、所属城市及删除时的版本，并按资源保存编码、标题或状态等快照。文本标识最多保留前 256 个 Unicode 码点，完整目标 ID 单独保存。地区和车库依靠 PostgreSQL 外键保护跨模块引用，应用层把 SQLSTATE `23503` 转为中文业务冲突。删除档案时数据库级联清理从属资料和收藏，服务预先取得会员实拍标识，在事务提交后清理对应的原件及缩略图。回滚保留关联记录与文件。

### 公开对象存储与表单上传

`media` 根包公开 `PublicObjectStorage`、`PublicObjectUpload` 和 `StoredPublicObject`。管理端通过 `POST /api/v1/admin/media/public` 上传获准公开的文件。请求须持 ADMIN 会话并回传 SPA CSRF，忽略城市头，可在档案创建前调用。服务按声明的 `mediaType` 探测文件头并核对实际字节数。主件和缩略图各自按核验格式确定 MIME 和扩展名。`usage` 从枚举映射为目录，例如 `LISTING_PUBLIC` 对应 `listing-public`。对象键由服务端生成，格式为 `<用途>/<UTC年>/<月>/<随机UUID>.<扩展名>`。

`put(command)` 同步消费输入流，写入准确的 Content-Type 和长度，按键原子创建，仅在完整发布后返回同一对象键及公开地址。冲突返回 409，存储不可用返回 503。输入格式不符返回 400，超量返回 413。Servlet 层为资料包预留单文件 512 MiB、整请求 520 MiB。媒体端点独立执行图片和视频限额。提高业务大小上限时应同步调整 Servlet 和反向代理限制，为缩略图及 multipart 分隔符留足空间。

| 访问级别 | 存储和读取边界 |
| --- | --- |
| PUBLIC | `PublicObjectStorage` 使用独占的公开 Bucket 或目录。已上传文件可通过公开源站访问。 |
| MEMBER_ONLY | `MemberMediaStorage` 使用会员实拍私有目录。读取时检查当前会话与档案可见性。 |
| PRIVATE_REVIEW_EVIDENCE | `BinaryObjectStorage` 使用独立私有凭证目录。读取预览要求报告归属、当前审核权限及城市授权。 |

本地默认使用 `provider=local`，根目录为 `./var/public-media`。服务账户应独占目录写权限，文件系统须支持硬链接。启动时核对公开根与两个私有根的实际位置，拒绝重叠。写入先在同一文件系统完成暂存，再以唯一键发布。只读 GET 对键执行完整白名单校验并拒绝符号链接。响应支持 Range，发送准确的媒体类型、`X-Content-Type-Options: nosniff` 及一年不可变公开缓存。GET 和 HEAD 的独立无状态安全链使缓存响应不携带 CSRF 或会话 Cookie。反代可将流量转发给这个端点。

`shared.domain.PublicMediaUrl` 接受无凭据的绝对 HTTPS 地址和上述严格格式的本站路径。档案 PUBLIC 媒体、CMS 公开素材、专区、活动和竞拍封面可直接保存回执地址。默认本地地址为 `/api/v1/public/media/<对象键>`。设置 `public-base-url` 后，本地适配器在基址后追加对象键。`prod` 启动时要求明确提供 HTTPS 基址，基址含凭据、查询或片段会导致配置绑定失败。

#### Cloudflare R2 与其他存储适配器

设置 `app.media.public-storage.provider=r2` 会选择内置 R2 适配器。后端使用 AWS SDK for Java 2.x 向 `https://<account-id>.r2.cloudflarestorage.com` 发送 S3 签名请求，区域固定为 `auto`。该端点适用于默认管辖区的 Bucket。客户端使用独立的 `public-base-url/<对象键>` 匿名读取。公开地址不含存储凭据、查询和片段。[R2 S3 API](https://developers.cloudflare.com/r2/api/s3/api/) · [R2 管辖区端点](https://developers.cloudflare.com/r2/api/tokens/)

```yaml
app:
  media:
    public-storage:
      provider: r2
      public-base-url: ${PUBLIC_STORAGE_BASE_URL}
      r2:
        account-id: ${R2_ACCOUNT_ID}
        bucket: ${R2_BUCKET}
        access-key-id: ${R2_ACCESS_KEY_ID}
        secret-access-key: ${R2_SECRET_ACCESS_KEY}
```

每个已校验的文件流单独执行一次 `PutObject`，传递服务端确定的 MIME 类型、精确字节数和 `If-None-Match: *`。R2 原子检查对象键并写入，已存在的键返回 412，后端映射为 409。缩略图或审计失败时，以 `DeleteObject` 补偿本次已经确认写入的对象。公开 Bucket 的权限和保留策略必须允许删除这些对象。Bucket、访问凭据、自定义域名及验收步骤见部署说明。[R2 条件写入](https://developers.cloudflare.com/r2/api/s3/conditional-operations/) · [R2 部署说明](../README.md#部署-cloudflare-r2)

其他厂商（如 S3、OSS 或 COS）可实现 `PublicObjectStorage` 并注册 Bean。部署方可用 `@ConditionalOnProperty` 按 `provider` 选择适配器，自定义 Bean 优先于内置实现。仅本地适配器注册本站文件读取路由。厂商依赖和密钥保留在基础设施层，上传用例、Controller 及使用回执的业务模块只依赖现有契约。

#### 审计与孤立文件

成功上传写入一条 `admin_audit_log`，模块为 `media`，动作为 `PUBLIC_MEDIA_UPLOADED`。操作者、请求 traceId、用途、媒体类型、原件和可选缩略图的对象键及字节数可用于盘点。审计短事务在文件写完后提交。后续缩略图校验、写入或审计失败，服务对本次已创建的键逐个调用幂等删除。清理失败会记录请求标识和对象键，便于重试。

运营人员关闭表单后，成功上传的对象可能尚未被任何业务记录引用。后续治理可以用存储清单与上传审计定位超过宽限期的对象，和各业务模块公开的引用清单核对，先生成待清理报告。执行删除前应再次核对草稿、已发布记录及缩略图引用，记录删除结果。对进程中断留下的未审计对象同样以存储清单盘点。当前交付只执行本次失败上传的补偿删除。

### HTTP 接口清单

以下路径相对 `/api/v1`。表内同一行的多个动作均为独立 HTTP 操作。可从版本化 OpenAPI 快照读取完整请求与响应字段。[OpenAPI 契约](openapi-v1.json)

| 资源 | 路径与方法 |
| --- | --- |
| 操作审计 | `GET /admin/audit-logs`，按操作者、模块、动作、目标类型、目标 ID、城市、起止时间分页。`GET /admin/audit-logs/facets` 返回库中已出现的 `modules`、`actions`、`targetTypes`，各自去重并升序排列 |
| 城市站点 | `GET`、`POST /admin/regions/cities`，`PUT /admin/regions/cities/{cityCode}`，`PATCH /admin/regions/cities/{cityCode}/status` |
| 行政区 | `GET`、`POST /admin/regions/cities/{cityCode}/districts`，`PUT /admin/regions/cities/{cityCode}/districts/{districtId}` |
| 档案资料 | `GET`、`POST /admin/listings`，`GET`、`PUT /admin/listings/{listingId}` |
| 档案运营 | 在 `/admin/listings/{listingId}` 下使用 `PATCH /availability`，`POST /rename`、`/aliases`、`/publish`、`/unpublish`，以及 `DELETE /aliases/{aliasCode}` |
| 公开素材 | `POST /admin/media/public` 上传主件和可选缩略图，201 返回表单地址与对象键 |
| 会员实拍 | `POST /admin/listings/{listingId}/real-shots` 使用 multipart，`DELETE /admin/listings/{listingId}/real-shots/{mediaId}` 以查询参数传版本 |
| 标签字典 | `GET`、`POST /admin/tag-groups`，`PUT /admin/tag-groups/{groupId}`，`POST /admin/tags`，`PUT /admin/tags/{tagId}`。字典中每个标签附带关联档案数 `listingCount` 与关联专区数 `collectionCount` |
| 专区 | `GET`、`POST /admin/collections`，`GET`、`PUT /admin/collections/{collectionId}`，`POST /admin/collections/{collectionId}/publish` 或 `/unpublish` |
| 档案审核 | `GET /review/listings`、`/review/listings/stats`、`/review/listings/{listingId}`，`POST /review/listings/{listingId}/verify` 或 `/revoke` |
| 档案批量审核 | `POST /review/listings/batch-verify`、`POST /review/listings/batch-revoke`，在请求城市按所选版本逐项核验或撤销 |
| 审核素材预览 | `GET /review/listings/{listingId}/real-shots/{mediaId}/{variant}`，变体为 `original` 或 `thumbnail` |
| 通知条 | `GET`、`POST /admin/content/notices`，`PUT /admin/content/notices/{id}`，`PATCH /admin/content/notices/{id}/status` |
| 公告与娱乐文章 | 在 `/admin/content/announcements` 和 `/admin/content/entertainments` 下分别提供集合 `GET`、`POST`，详情 `GET`、`PUT /{id}`，以及 `POST /{id}/publish`、`/{id}/unpublish` |
| FAQ | `GET`、`POST /admin/content/faqs`，`PUT /admin/content/faqs/{id}`，`POST /admin/content/faqs/{id}/publish` 或 `/unpublish` |
| 报告工作台 | `GET /review/reports`、`/review/reports/stats`、`/review/reports/{id}`、`/review/reports/{id}/events`，`POST /review/reports/{id}/approve`、`/reject`、`/revoke` |
| 报告置顶 | `PATCH /admin/reports/{id}/pin`，仅已通过且合规有效的报告可变更置顶状态 |

档案核验和报告批准均须提交当前 `expectedVersion`，并分别确认 `contentLawful` 与 `publicationAuthorized`。报告批准请求另须提交 `evidenceVerified`、`authorizedMediaBonus`、`publicSignatureAuthorized`，分别表示凭证核验结果、实拍奖励资格和公开署名授权。V23 将年龄资料与核验条件分离，保留既有审核记录、发布状态和版本。

档案队列默认待核验，报告队列默认待审核。报告队列可按审核状态（含 `ALL`）、合规状态、档案、凭证及置顶标志筛选。当日通过量按 UTC 自然日内的通过决策计数，历史事件按发生时间正序返回。CMS 沿用 CommonMark 正文和 HTTPS 外链校验。公告、娱乐文章的未来发布时间是公开读取的生效起点，FAQ 编辑时间由服务端时钟给出。

## 账号、激励与竞拍管理

账号、激励与竞拍管理接口使用 `/api/v1/admin` 前缀、管理员会话和既有 SPA CSRF。仅具 MEMBER 或 REVIEWER 角色的主体访问返回 403，游客返回 401。账号、运营规则与竞拍场次的版本由服务端给出，单条请求中的 `expectedVersion` 过时返回 409 `CONFLICT`。分城覆盖和会话全量吊销按锁定账号时的当前状态执行，人工调账按业务键去重，日榜按 UTC 日期去重。所有管理端读写都使用显式目标。

### 会员治理、激励与竞拍的批量写入

下表路径相对 `/api/v1/admin`。版本化操作提交 `items: [{id, expectedVersion}]`，其中 `id` 为 UUID，`expectedVersion` 为已读的非负整数。各批次至少一项。目标重复、超量或缺少必填字段时整批返回 400，首项也不写入。所有 `reason` 均要求 1–500 个字符且含非空白字符。

| 方法与路径 | 上限 | 请求与执行约束 |
| --- | ---: | --- |
| `POST /users/batch-suspend`、`POST /users/batch-activate` | 100 | 版本化账号与 `reason`。停用同时吊销有效会话，恢复成功返回保存后的账号版本 |
| `POST /users/batch-revoke-sessions` | 100 | `userIds` 与 `reason`，禁止吊销操作者自己的全部会话 |
| `PUT /users/batch-review-cities` | 100 | `userIds`、`reason` 与 `cityCodes`。首项前经启用站点目录校验所有城市，再逐账号核对有效审核员资格和最新目录。空数组清空动态分城 |
| `POST /incentives/activities/batch-publish`、`POST /incentives/activities/batch-archive` | 100 | 版本化活动 |
| `POST /incentives/activities/batch-delete` | 100 | 版本化活动与 `reason`。仅草稿或已归档活动可删除 |
| `POST /incentives/tasks/batch-status`、`POST /incentives/tasks/batch-delete` | 100 | 版本化任务。启停另传布尔值 `enabled`，删除另传 `reason`，仅已停用且无会员进度或领取记录的规则可删除 |
| `PUT /incentives/tasks/{taskId}/members/batch-progress` | 100 | `items: [{userId, observedValue}]`，按会员去重，累计值为非负整数。较小的观测值保留已有进度 |
| `PUT /incentives/speech-samples/batch` | 200 | `items` 每项含 `telegramUserId`、`statDate`、`messageCount`、`sampledAt`。按外部标识和 UTC 日期的组合去重。回执标识为 `telegramUserId:statDate` |
| `POST /incentives/rankings/batch-settle` | 31 | `statDates` 为不同 UTC 统计日，按日期升序执行并返回明细。未结束日为单项 `CONFLICT`，已结算日重放成功，奖励与审计均只写一次 |
| `POST /incentives/accounts/batch-adjustments` | 100 | `userIds`、`batchIdempotencyKey`、`kind`（`POINTS` 或 `REPUTATION`）、`direction`（`CREDIT` 或 `DEBIT`）、正整数 `amount` 与 `reason`。金额作用于每位会员 |
| `POST /auctions/batch-activate`、`POST /auctions/batch-settle` | 50 | 版本化场次。手结复用到期交割用例，未到期、已结算和已取消场次各自返回 `CONFLICT` |
| `POST /auctions/batch-cancel`、`POST /auctions/batch-delete` | 50 | 版本化场次与 `reason`。取消逐场全额退款，删除保留状态、零出价、无持仓与无资格历史约束 |

`shared.batch` 在当前请求线程为每项开启 `REQUIRES_NEW`、`READ_COMMITTED` 事务。停用自身返回单项 `FAILED / CONFLICT`。停用管理员先取得 `identity:admin-governance` 事务锁，再用新的语句快照检查其他 ACTIVE 管理员。两批互停同时等待治理锁时，后取得锁的一方可见前一笔提交，并保留最后一名活跃管理员。

批量人工调账的批次键为 1–40 个字符，禁止空白和控制字符。每个目标的单笔键为 `batch:<批次键>:<32位无横杠会员UUID>`，最长 79 字符。会员顺序、失败项重试以及批次拆分均不影响派生键。单笔服务按原有锁序核对账号、账本、方向及金额。命中原分录即恢复原回执并计入成功，同键改金额等语义变化产生单项 `CONFLICT`。余额不足仅回滚该会员的事务，停用账号仍可处理争议账目，敏感原因按单笔规则脱敏。批量接口仅返回逐会员的操作状态。

采样沿用单条同步的成功跳过语义。未绑定有效会员、统计日已结算、采样时间早于或等于已保存时间，均保留原数据。竞拍取消按场次锁定全部持仓，依现有顺序退还每位参与者的冻结积分。任一退款失败时，该场先前的退款、持仓变更和成功审计一并回滚，其他场次继续执行。

完成预检的批次返回 HTTP 200 及 `BatchOperationResult`。除日榜按日期升序外，明细按输入顺序排列。成功的版本化更新返回实际保存的版本。删除、会话吊销、分城替换、进度及采样同步、日榜补结和人工调账的 `version` 为空。单项失败通过 `errorCode` 与 `detail` 表达，客户端可只重试失败目标。[OpenAPI 契约](openapi-v1.json)

### 会员、会话与审核授权

审核员的城市范围保存在 `reviewer_city_grant`。账号与城市组成主键，反向索引支持按城市查审核员。城市授权全量替换，空集合即撤回全部动态分配。写入前用共享端口 `ReviewCityDirectory` 核验城市已启用。动态授权查询每次同时检查账号为 ACTIVE、持有 REVIEWER 角色、且存在对应分城。档案、报告和私有审核材料均通过 `ReviewCityAuthorizer` 当场取得结果。撤销 REVIEWER 同事务清空动态记录，重新授予角色须重新分城。

管理员停用自身、移除自身 ADMIN 角色、吊销自身全部会话或解绑自身 Telegram 时返回 409。可能减少有效管理员数的事务先取得 `identity:admin-governance` 事务锁，再锁定目标并统计其他 ACTIVE 管理员。这样两个管理员同时操作不同账号时，后取得治理锁的事务可以看到前一笔提交。停用与批量吊销共享账号锁，签发会话时也与该锁协调。恢复账号后原设备须重新登录。Telegram 风控解绑对未绑定账号返回 404，保留既有邀请资格事件及奖励流水。后台用户投影仅选择账号资料、绑定摘要、权限、统计和版本。

### 运营配置与人工记账

新建活动为 DRAFT，发布后沿用会员端的半开活动窗口。任务编码唯一，重复编码返回 409。任务修订后，后续领取以最新目标和奖励为准。已领取人数由已提交的进度记录汇总。徽章按级别顺序锁定四行，在一个事务内校验所有门槛严格递增，第一级门槛固定为零。每级徽章记录版本、最后修改时间及操作者。

资格台账与管理日榜通过 `identity` 根包公布的 PostgreSQL 只读视图 `identity_admin_member_directory` 获取用户名和昵称，在数据库内完成检索和分页。停用会员的历史归属仍可核对。

管理端日榜展示参榜人数、分页名次及会员用户名。`q` 按用户名或昵称模糊匹配，筛选结果保留全榜名次和全榜人数，分页总数按匹配项计算。会员端沿用独立投影，榜单仅展示首个 Unicode 字符加 `***` 的脱敏名称。开放日按已有发言快照、有效账号和 Telegram 绑定计算名次，结算日直接读取发奖时冻结的成绩。手动补结与调度器共用日期锁和结算用例，未结束的 UTC 日期返回 409。空榜也会关闭。同日重试返回首次的结算时间、人数和 `alreadySettled: true`，仅实际完成补结的人工操作记一次审计。

人工调账使用 `MANUAL_CREDIT` 和 `MANUAL_DEBIT`。积分人工分录的冻结差额固定为零，扣减以可用积分或信誉余额为上限。人工变更信誉只写信誉账本，跨过里程碑时也遵循这一规则。两本流水原有的追加触发器、全局键登记及余额下限继续生效。

首次调账通过 `UserProfileLookup.accountExists` 确认目标账号存在，缺失返回 404。已停用账号也可处理争议账目。未开户时，读取返回零快照，实际记账才开户。幂等键为 1–80 个字符，禁止空白键和控制字符。服务端将 `manual-adj:` 与请求键拼接，按账户行、业务键的顺序取得锁。目标、账本、方向、金额相同的重试从不可变分录恢复原回执，即使期间余额发生其他变化或账号已停用，仍返回原分录 ID 与原变动前后余额。同键异义返回 409。首次和重放均返回 201。原因长度为 1–500 个字符，账单和审计使用处理后的文字，识别到凭据或联系方式等敏感格式时整条隐去。账户、分录、唯一键和后台审计同事务提交。

### 竞拍管理与资金交割

SCHEDULED 场次允许检查和修订，会员大厅、详情和出价历史在上架后开放。默认起拍价 200、步长 100，最后 60 秒内出价延长 30 秒，最多累计延长 300 秒，中标资格为 SAPPER（工兵）。创建时可直接选 ACTIVE。已上架场次仅在开始前且零出价时可修订。省略规则沿用已有配置。激活要求尚未到达原定截止时间。

取消、到期交割和会员出价先锁同一场次。取消按 PostgreSQL 的 `user_id ASC` 依次退回每名参与者的整笔持仓，使用 `auction-cancel-refund:<场次>:<会员>` 登记积分分录。场内最高出价人与出价次数保留为历史事实，个人冻结归零，持仓变为 REFUNDED。场次、所有账户、持仓和含退款人数及总额的审计共同提交，任何一笔退款失败都会回滚整个取消事务。重复取消返回 409。包含零出价在内的 CANCELLED 场次归入会员大厅 ENDED，终态详情以实际发放的资格判断中标人。

单场退款总额使用非负 Long。出价时按新增冻结差额校验总额仍可表示，只有金额与出价次数可能触及上限时才汇总持仓。若持仓合计超过 `Long.MAX_VALUE`，管理详情仍可查看完整精度的总额，取消会在转账前返回 409。该场次仍可在到期后逐人正常交割。

管理员手结只接受已到实际截止时间的 ACTIVE 场次，复用定时结算的中标核销、落标返还和资格发放事务。提前手结、重复手结或对取消场次手结均返回 409。场次列表的时间筛选使用创建时间半开区间 `[from, to)`。

### 账号与运营管理接口

以下路径相对 `/api/v1/admin`。字段、成功响应与错误响应见版本化契约。[OpenAPI 3.1 快照](openapi-v1.json)

| 资源 | 方法与路径 | 用途 |
| --- | --- | --- |
| 会员 | `GET /users`，`GET /users/{userId}` | 按 q、status、role、telegramBound 检索，查看账号治理详情 |
| 账号状态 | `POST /users/{userId}/suspend`、`POST /users/{userId}/activate` | 停用并吊销会话，或恢复账号 |
| 会话 | `POST /users/{userId}/sessions/revoke-all` | 返回实际吊销设备数 |
| 角色与分城 | `PUT /users/{userId}/roles`、`PUT /users/{userId}/review-cities` | 替换角色或动态分城 |
| Telegram | `DELETE /users/{userId}/telegram` | 按原因和版本风控解绑 |
| 邀请关系 | `GET /referrals` | 返回邀请双方的用户名与昵称。按邀请人、受邀人和资格状态筛选，`q` 模糊匹配任一方的用户名、昵称或实际使用的邀请码 |
| 活动 | `GET`、`POST /incentives/activities`，`PUT /incentives/activities/{id}` | 发布状态分页、建立草稿、修订资料 |
| 活动上下架 | `POST /incentives/activities/{id}/publish`、`POST /incentives/activities/{id}/archive` | 发布或归档指定版本 |
| 任务 | `GET`、`POST /incentives/tasks`，`PUT /incentives/tasks/{id}`，`PATCH /incentives/tasks/{id}/status` | 规则、已领取人数与启停 |
| 徽章 | `GET /incentives/badges`，`PUT /incentives/badges/{code}` | 查询四级配置，修订对应级别 |
| 发言日榜 | `GET /incentives/rankings/{statDate}`，`POST /incentives/rankings/{statDate}/settle` | 查看实时或终榜，补结历史日 |
| 会员账本 | `GET /incentives/accounts/{userId}`、`/incentives/accounts/{userId}/points-ledger`、`/incentives/accounts/{userId}/reputation-events` | 余额快照与两本不可变流水 |
| 人工调账 | `POST /incentives/accounts/{userId}/adjustments` | 按幂等键增减指定账本 |
| 场次 | `GET`、`POST /auctions`，`GET`、`PUT /auctions/{auctionId}` | 筛选、创建、查看详情及编辑 |
| 场次操作 | `POST /auctions/{auctionId}/activate`、`POST /auctions/{auctionId}/cancel`、`POST /auctions/{auctionId}/settle` | 上架、取消并退款、到期手结 |
| 竞价与持仓 | `GET /auctions/{auctionId}/bids`、`GET /auctions/{auctionId}/holds` | 分页核对出价与担保状态 |
| 中标资格 | `GET /auctions/qualifications` | 返回中标会员的用户名、昵称和场次标题。按会员、场次和资格编码筛选，`q` 模糊匹配会员用户名、昵称或场次标题 |

## 后台运维与统计

运维与统计接口位于 `/api/v1/admin` 下并要求 ADMIN 会话。管理端忽略 `X-City-Code`。支持分城的查询显式接收 `cityCode`，省略即查询全站。运维 POST 均校验 SPA CSRF，要求填写 1–500 字的非空白 `reason`，并以服务端请求标识关联 `admin_audit_log`。分页复用零基页号、默认 20 条、最多 100 条和最大偏移 10,000 的契约。

### 私有凭证的访问与销毁

处理任务仅关联私有审核资产。列表和重试回执均使用字段白名单，提供任务状态、尝试次数、稳定的故障类别、下次执行时间，以及城市、报告归属、处理状态和保留期。审核员读取预览仍须通过原有报告对象鉴权。访问审计按记录上的城市和角色还原当时的授权决定，可通过 `traceId` 关联请求。

仅允许重试仍在保留期、尚未销毁的 FAILED 任务。服务锁定资产与任务后，将尝试次数归零、错误清空、任务和资产处理状态恢复为 PENDING，写入 `MEDIA_JOB_RETRIED` 后一并提交。后台扫描器随后领取任务。

已到保留期的凭证和长期未认领的私有上传共用逐条销毁流程。孤立上传的保留时长由 `app.media.orphan-retention` 配置，默认 24 小时，独立于整个凭证的 `app.media.retention`（默认 30 天）。扫描器使用 `FOR UPDATE SKIP LOCKED`，每轮对两类资产各处理最多 20 份。销毁原件、预览和处理任务后保留资产行、递增版本并写入 `purged_at`。依据私有资产表约束，未绑定资产上的认领摘要必须保留。绑定在持有同一资产锁时检查销毁标记和到期时间，并在令牌核验后检查原件存在。删除文件后若数据库事务中断，缺件资产仍留在清理队列。达到孤立扫描阈值但原件完好的上传，在扫描器领取前仍可绑定。

人工维护按过期、孤立顺序扫描，两个队列各有独立的 `limit` 配额。两类条件可以重叠，一次实际销毁只计入领取它的队列。每份单独提交，进程中断后可从剩余资产继续，整批完成后独立提交一条 `MEDIA_MAINTENANCE_PURGE` 审计。响应中的两个 `hasMore` 来自清理后的候选查询，因此关闭孤立清理时也能看到积压。

### Modulith 发布记录与重投

`shared.system` 直接从发布表查询投递元数据。列表和重投回执均显式选择发布 ID、监听器、事件类型、状态、发布时间、最近重投时间和尝试次数。事件正文可能包含消费者专用的业务信息，仅框架投递路径需要反序列化。健康统计将超过五分钟仍无进展的 PUBLISHED、RESUBMITTED 记录标为积压，以最近重投时间或初次发布时间为起点。完成量按过去 24 小时的 UTC 完成时间计算。

单条重投先检查记录存在且仍未完成，遇到 PROCESSING 返回 409，防止正在执行的监听器再收到同一请求。已处于 RESUBMITTED 的记录由框架继续处理，人工重复认领同样返回 409。按时间重投通过 `/resubmit-failed` 依据原始发布时间筛选 FAILED，使用发布时间及 UUID 升序选择最多 100 条。手工重投通过 Spring Modulith 2.2 的 `EventPublicationRegistry.processIncompletePublications` 筛选并认领选定的发布，允许恢复仍为 PUBLISHED 的单条记录。事务事件监听器按原标识接收发布，缺失的监听器由注册表按失败策略处理。业务消费者以原业务键去重。注册表在筛选前加载未完成发布集合，100 条上限约束每批认领量。

每次认领在短事务内持锁复核状态与尝试次数，行锁在调用监听器前释放。无法解码的载荷保持原状态，单条返回 409，批量跳过。批量响应中的 `matchedCount` 为本批选中的条数，`resubmittedCount` 为框架实际接受数，`hasMore` 表示选取时发现了第 101 条候选。消费者实际完成时间可晚于运维回执。单条与按时间重投分别独立记录 `MODULITH_EVENT_RESUBMITTED` 和 `MODULITH_FAILED_EVENTS_RESUBMITTED`。

### 勾选任务与发布记录

管理员可向 `POST /api/v1/admin/media/jobs/batch-retry` 提交 `reason` 和 `jobIds`，或向 `POST /api/v1/admin/system/events/batch-resubmit` 提交 `reason` 和 `publicationIds`。原因须为 1–500 个字符且含非空白字符。每个列表接受 1–100 个互不重复的非空 UUID。请求级校验失败返回 400，整个批次均未执行。

`shared.batch` 按提交顺序逐项调用已有的单条服务。任务状态、保留期和销毁标记在原有的资产锁与任务锁下复核。事件单项沿用框架短事务认领，在调用监听器前释放行锁。已完结、PROCESSING、RESUBMITTED 或载荷不可解码的发布得到单项 `CONFLICT`，缺失目标得到 `RESOURCE_NOT_FOUND`。其他勾选项继续执行。批次返回 HTTP 200 和 `BatchOperationResult`，各项的 `version` 为空。成功项分别沿用 `MEDIA_JOB_RETRIED` 或 `MODULITH_EVENT_RESUBMITTED` 审计，操作者、原因及请求号可用于核对本次操作。

### 管理台账同步下载

下表路径均相对 `/api/v1/admin`，使用 GET 和 ADMIN 会话。可选查询参数 `format` 接受 `csv`（默认）或 `xlsx`。两种附件沿用对应 JSON 列表的筛选条件和稳定排序。时间范围沿用左闭右开区间，日榜保留全榜名次。

| 路径 | 筛选条件 | 导出内容 |
| --- | --- | --- |
| `/audit-logs/export` | actorUserId、module、action、targetType、targetId、cityCode、from、to | 操作者、角色、动作、目标、城市、traceId 与发生时刻 |
| `/media/audit-logs/export` | assetId、reportId、actorUserId、cityCode、action、granted、from、to | 凭证与报告标识、操作者、授权决定、城市、traceId 与发生时刻 |
| `/referrals/export` | inviterUserId、inviteeUserId、status、q | 邀请双方站内标识、用户名、昵称、资格状态、创建和生效时刻 |
| `/auctions/qualifications/export` | userId、auctionId、qualificationCode、q | 中标会员、场次、资格及授予时刻 |
| `/incentives/rankings/{statDate}/export` | UTC 路径日期 statDate、关键词 q | 实时榜或已结算成绩中的统计日、会员、全榜名次、发言数和奖励积分 |
| `/users/export` | q、status、role、telegramBound、reviewCityCode | 站内账号标识、用户名、昵称、治理状态、角色、绑定标志、版本及注册时刻 |
| `/listings/export` | cityCode、districtId、publishStatus、complianceStatus、availabilityStatus、q | 档案标识、城市、行政区、编号、花名、营业和核验发布状态、版本及修改时刻 |

各模块在参数化 SQL 中单独列出下载字段。审计自由文本和详情、会话与认领令牌、密码摘要、私有对象键和联系渠道均排除在导出投影外。表头来自投影列名，两种格式共用单元格类型白名单。以 `=`、`+`、`-`、`@`、制表、回车或换行开头的文本加单引号。时间戳列后缀为 `_utc`，使用 ISO-8601 的 UTC `Z` 格式，统计日使用 UTC 日期 `YYYY-MM-DD`。

`shared.export` 在可重复读事务内逐行读取 JDBC 游标。`app.export.sync-max-rows` 默认允许 10,000 条数据，SQL 最多多取一行。超过配额时，服务端在发送附件头前返回 HTTP 400 `BUSINESS_ERROR`，提示缩小筛选范围或改用异步导出任务。

CSV 响应使用 `text/csv; charset=UTF-8`，保留 UTF-8 BOM、逗号、双引号转义和 CRLF 行尾。XLSX 响应使用 `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`。Apache Fesod 每批最多追加 1,000 条数据。`app.export.max-rows-per-sheet` 控制每张表的物理行数，默认 500,000，允许范围为 2 至 1,048,576。每张表含一行表头，达到容量后下一条数据从 `Sheet2`、`Sheet3` 等新表继续。空结果也可下载表头。

服务端将附件流式写入随请求关闭并删除的临时文件。文件生成后，短事务记录审计，再将文件发送至客户端。两种格式沿用审计动作 `ADMIN_CSV_EXPORTED` 和目标类型 `CSV_EXPORT`，以便按历史条件查询。目标标识为服务端台账名，详情只含小写 `format` 和实际数据行数 `exportedCount`，空结果记零行。响应均带 `Content-Disposition: attachment`、`Cache-Control: no-store` 和 `X-Content-Type-Options: nosniff`。下载传输期间数据库连接已释放。

### 异步导入导出任务中心

管理端任务根路径为 `/api/v1/admin/data-transfer/jobs`。提交和取消均要求 ADMIN 会话、SPA CSRF，并在同一事务写入 `admin_audit_log`。创建请求返回 HTTP 202 和待执行任务，`id` 可用于轮询详情。

| 方法与相对路径 | 用途 |
| --- | --- |
| `POST /exports` | JSON 示例 `{"dataset":"audit-logs","format":"XLSX","readStrategy":"KEYSET"}`。也支持 `users`，可用 `from`、`to` 筛选发生或创建时刻的 UTC 半开区间 |
| `POST /imports/speech-samples` | multipart 文件字段 `file`，支持 UTF-8 CSV（可带 BOM）和 XLSX。仅接受查询参数 `writeStrategy` 覆盖默认批写策略。传入 `dryRun` 或其他参数返回 400，不暂存文件或提交任务 |
| `GET` 根路径 | 按 `status`、`createdBy` 和零基 `page`、`size` 分页 |
| `GET /{id}` | 查看状态、行数、版本、耗时、附件可用性及提交请求的追踪标识 |
| `POST /{id}/cancel` | 提交 `{"expectedVersion":1}`。版本过时或任务已结束返回 409。后台计数更新保留当前生命周期版本 |
| `GET /{id}/result`、`GET /{id}/errors` | 流式下载已完成的成品或 XLSX 错误回执。附件过期或缺失返回 404 |

发言导入的每张工作表均从同样的四列表头开始。Telegram 大整数标识在 Excel 中应使用文本格式，以保留完整精度。CSV 示例使用 ISO 日期与 UTC 时刻。

```csv
telegramUserId,statDate,messageCount,sampledAt
123456789,2026-01-01,42,2026-01-01T12:00:00Z
```

采样按有效 Telegram 绑定解析会员，批量获取统计日共享锁并复核日结状态。相同会员和日期保留最新采样，同一数据库微秒内保留先到值。旧值重放计入已处理行。非法值、无有效绑定和已结算日期进入错误表，每行保留工作表序号、原行号、输入列和中文原因。错误行允许其他有效行继续提交，任务可处于 `SUCCEEDED` 且 `failedRows > 0`。取消或整体失败后，先前成功提交的批次及计数保留。每批业务数据和进度在同一个事务提交；取消先提交时，在途批次整体回滚。

`shared.transfer` 仅发现注册为 Bean 的 `LargeExportProvider`、表格策略 `LargeImportHandler` 和结构化文件策略 `FileImportHandler`。审计与身份模块分别提供白名单投影，激励模块提供发言写入策略。导入提交、执行及完成审计按注册的处理器类型区分文件与表格，旧任务缺少 `options` 时按空映射读取。完成审计直接取已锁定任务的失败行数。导出和错误回执共用 CSV、XLSX 格式映射，以及同步下载的单元格净化、UTC 表示和 XLSX 自动分表逻辑。

| 配置项（前缀 `app.transfer.`） | 默认值 | 含义 |
| --- | --- | --- |
| `read-strategy`、`fetch-size` | `KEYSET`、2,000 | KEYSET 每页按时间和 UUID 倒序续读，释放连接后编码，各页反映各自的提交快照。CURSOR 使用独立只读连接、关闭自动提交，以服务端游标读取单一快照 |
| `write-strategy`、`batch-size` | `JDBC_BATCH`、2,000 | JDBC 批写或 `PG_UNNEST` 类型数组单语句写入，共用主键排序及带采样时刻条件的 UPSERT |
| `progress-interval` | 10,000 | 导出每达到指定行数持久化进度，导入每个已提交批次更新。完整读取结束后确定 `totalRows` |
| `export-concurrency`、`import-concurrency` | 2、1 | 独立执行器的工作槽数，导入接收亦设独立限额。调整时给 HTTP、控制事务及日结保留连接 |
| `queue-capacity`、`poll-interval` | 32、1s | 每个方向的额外等待名额及队列领取周期。`APP_TRANSFER_QUEUE_CAPACITY` 可覆盖等待名额。默认允许 1 个导入任务运行、32 个分卷排队，配额满返回 503 |
| `work-directory` | `var/data-transfer` | 使用服务账号独占的 `0700` 私有目录，路径须为真实目录。上传原件、共享字符串索引和 XLSX 临时文件均放入任务专属子目录 |
| `retention`、`cleanup-interval` | 24h、15m | 完成后附件可下载的时长及文件清扫周期。到期立即停止下载，数据库保留任务历史 |
| `max-upload-size` | 512MB | 单个导入文件上限。部署可通过 `APP_TRANSFER_MAX_UPLOAD_SIZE` 设置，并协调 `APP_MULTIPART_MAX_FILE_SIZE`、`APP_MULTIPART_MAX_REQUEST_SIZE` 及入口代理的请求体上限 |

默认导入并发为 1，另有 32 个等待名额。每份按 512 MiB 计，33 份原件可占 16.5 GiB。还需为接收中的文件、已完成任务的保留期、临时文件、导出及错误回执留出空间。接收前检查服务账号在工作卷上的可用字节，不足以写入本次原件时返回 503，不登记任务。该检查不预留磁盘，部署方仍须监测实际余量和并发写入。

一个数据库的所有服务实例须访问同一持久工作目录，文件系统须支持进程间文件锁。取得工作卷锁的调度器恢复等待队列，将中断的运行任务标记为失败并保留已提交计数。下载只根据受控任务标识及格式打开固定文件，拒绝符号链接，返回 `Cache-Control: no-store` 和 `X-Content-Type-Options: nosniff`。

#### 车库资料包导入

管理台从「车库档案 → 导入资料包」或任务中心的「发起异步导入 → 车库档案资料包」进入。界面默认开启只预检，预检后可保留文件并关闭开关提交正式导入。以下路径相对 `/api/v1/admin`，均要求 ADMIN 会话。POST 均使用 multipart 字段 `file`，遵守 SPA CSRF，不读取 `X-City-Code`。

| 方法与路径 | 用途 |
| --- | --- |
| `GET /data-transfer/templates/catalog-bundle` | 下载 [manifest.json 示例](../src/main/resources/catalog/manifest.json)，带 `Cache-Control: no-store` 和 `X-Content-Type-Options: nosniff` |
| `POST /data-transfer/jobs/imports/catalog-bundle` | 上传不超过 512 MiB 的 JSON 或 ZIP。返回 202 及任务 ID。V24 仅对导入增加这两种格式，导出仍限 CSV、XLSX |
| `GET /data-transfer/jobs/{id}` | 轮询 `status`、`processedRows`、`failedRows`、`totalRows`、`errorsAvailable`。任务的 `params.options` 保留显式覆盖参数 |
| `GET /data-transfer/jobs/{id}/errors` | 下载逐行 XLSX。原行号从 1 开始，按 `listings` 数组下标加一定位，附 `sourceRef`、`displayCode` 和中文原因。同一行的独立问题合并展示，文件级错误以 `manifest.json` 或 `assets/` 定位 |
| `POST /media/public` | 按原有上传契约提交 `mediaType` 和 `file`，使用回执的 `url`、可选 `thumbnailUrl`。保留公开上传审计 |
| `POST /listings/import-media/member` | 静默暂存一份实拍，返回 201 和 `stagedMediaId`、`mediaType`、`sha256`、`expiresAt`。没有公开地址或读取权限 |

**第一版清单。** 参见 [JSON Schema](catalog-bundle-v1.schema.json)。纯 JSON 使用预上传引用。标准 ZIP 根目录含唯一的 `manifest.json`，媒体位于 `assets/`。清单结构按白名单解析，拒绝重复键、未知属性、客户端主键、核验与发布状态、审核主体和版本。只允许 `schemaVersion = 1`。每条档案可以独立失败。

| 查询参数 | 清单缺省值与行为 |
| --- | --- |
| `cityCode` | 取清单中的已启用城市。显式覆盖参数优先，管理端不继承浏览城市 |
| `autoCreateDictionaries` | 默认 `false`。开启时先同步行政区、标签组、标签，仅创建不存在的编码 |
| `fallbackDistrictCode` | 默认无。先按同城启用区编码，再按同城启用区名称唯一匹配。两个输入都缺失时才使用兜底编码 |
| `mediaPolicy` | 默认 `COVER_PUBLIC_REST_MEMBER`，只公开首张图片，其余图片和视频均属会员实拍。全为视频时没有公开封面。`ALL_PUBLIC` 公开所有素材。单项 `accessLevel` 优先 |
| `dryRun` | 仅作为查询参数，API 默认 `false`。传 `true` 时在内存模拟字典补缺、占号及认领，核对文件签名和暂存摘要。只写任务、任务审计、工作卷原件和错误回执，不写业务表、公开存储和会员私有目录 |

布尔查询参数仅接受 `true` 或 `false`。预检结束后以 `processedRows - failedRows` 得到可导入行数，`SUCCEEDED` 仍可能有拒绝项。若任务被取消，先前已提交的字典和档案保留。正式提交会重新检查冲突与有效期，预检不会锁定编号或延期暂存。

- `region.DistrictImportPort` 在地区模块内按 `(cityCode, code)` 补缺，不恢复停用区。标签组和标签在车库按全站 `code` 补缺。既有字典名称和排序不变。`tagCodes` 和 `tagNames` 按编码与组内名称合并去重，未知或歧义项列入回执。
- `duplicatePolicy` 仅支持 `SKIP_AND_REPORT`。同城展示编号和历史别名交叉检查，批内冲突、已有草稿或已发布编号均拒绝整行。报价与联系方式按各自数组顺序编号，仅当省略 `currency` 或 `serviceCount` 时分别默认 CNY 和 1 次，显式 `null` 拒绝该行。最低价只计人民币。空白联系链接按未提供处理，服务端派生可用性并校验 HTTPS。
- `Listing.draft` 固定产生 `DRAFT + PENDING`，核验人、核验时间、发布时间为空，首次保存版本为 0。年龄按 V23 可省略或为非负整数。公开展示的徽标和日期不代替内部审核。批量保存不登记 `ListingPendingReviewEvent`，不逐项写档案或实拍审计。传输中心记录提交、取消以及 `DATA_IMPORT_COMPLETED` 汇总。后台用 `TransferTask.createdBy` 在 Java 25 的 `ScopedValue` 范围内设置 JDBC 审计人，退出即恢复，不授予线程登录权限。
- 先校验完整清单结构，字典独立提交，档案逐行使用短事务。带媒体的行在处理文件前先无锁筛查同城编号，减少重复上传。每条档案批量合并历史别名，只冻结一次集合。正式导入完成媒体处理后才取得同城导入事务锁，核对当前编号与全部历史别名。保存档案前通过 `DistrictImportPort` 再次检查同城和两级启用状态，并持共享行锁至本行提交。中途停用仅拒绝受影响的后续行，预检使用的模拟行政区标识不参与数据库锁定。每条档案、全部从属记录、暂存认领和进度同时提交。业务拒绝、数据库约束冲突或取消导致回滚时，只补偿删除该事务新写的公开对象和会员文件。已有外链和预上传原件不参与删除。公开文件经 `shared.media.PublicMediaWriter` 交给 `media` 实现和既有 `PublicObjectStorage`，没有新增模块依赖。

**媒体安全边界。** 只接受标准 UTF-8 单卷 ZIP、存储或 Deflate 压缩，最多 10,001 个条目（含目录和清单），中央目录最多 8 MiB，解压总量最多 1 GiB。限制实际读取长度并核对 CRC，拒绝绝对路径、点段、反斜杠、重复名称、符号链接及本地文件头和中央目录名称不一致的条目。只读流不按归档路径解压落盘。重复引用的累计展开量另限 1 GiB。基础资料无效时，预检仅补充媒体错误，不扣展开额度。通过签名及大小校验后，在打开或模拟打开原件前比较剩余额度。超出时本次不扣减，已经读取的字节即使事务回滚也不返还。清单单条档案最多 2 MiB、10 万个 JSON 令牌，字典块最多 8 MiB、30 万个令牌。

三种来源必须三选一。公开链接填写 `publicUrl` 及 `declaredType`，只校验 `PublicMediaUrl`，服务器不抓取外链。ZIP 的 `bundlePath` 和暂存的 `stagedMemberMediaId` 按实测类型处理，若另填 `declaredType` 则必须一致。`MediaUploadInspector` 检查图片不超过 10 MiB、视频不超过 50 MiB，允许 `.img` 等非标准后缀。暂存实拍须解析为 `MEMBER_ONLY`，推荐显式指定该级别。`url` 和 `thumbnail_url` 均为空，原件只保存在 `MemberMediaStorage`。公开媒体写入后可由公开源站访问，上传前须确认具备公开授权。

**大包迁移与恢复。**

1. CLI 先提交仅含字典的清单，将 `listings` 设为 `[]`，传 `autoCreateDictionaries=true`。检查任务终态和错误数。此步骤允许重复执行。
2. 以文件为断点记录本地源标识、摘要、公开回执或私有暂存标识和截止时间。中断后重用仍有效的回执，未完成的单个文件从头重传。每份会员实拍的暂存标识仅限原管理员认领一次，不能跨档案复用。
3. 生成轻量 JSON。每条 `media` 使用例如 `{"declaredType":"IMAGE","publicUrl":"https://example.org/cover.jpg"}` 或 `{"accessLevel":"MEMBER_ONLY","stagedMemberMediaId":"<上传回执 UUID>"}`。先以 `dryRun=true` 上传，再提交修正后的正式清单。下载错误回执后只重试未成功的行。
4. V25 建立 `catalog_staged_member_media`，有效期 `app.catalog.staging-retention` 默认 7 天。正式认领与清理通过行锁互斥，认领沿用原文件 UUID，删除暂存记录。过期清理按 `app.catalog.staging-cleanup-interval`（默认 5 分钟）每轮至多 100 件，使用 `FOR UPDATE SKIP LOCKED`，V28 对删除失败的记录累计失败次数，首次等待 5 分钟，随后按倍数递增，最长 6 小时。按下次可清理时间和标识领取，后续到期件可以继续清理。清理重试不延长认领期限。

### 工作台统计与索引

六个业务工作台各自在本模块的只读事务中以单条 SQL 汇总，前端可独立刷新每个工作台。时间窗口使用注入的 UTC 时钟。地区分别统计城市与行政区的启用状态。档案按管理端可见的全部生命周期状态统计，合法但没有匹配数据的城市返回零。指定城市的 CMS 统计包括该城及全站通知与 FAQ，公告和娱乐按该城归属计算。通知与激励活动使用左闭右开的生效窗口。用户角色、绑定和邀请分别聚合，避免同一账号重复计数。未结算发言日按有采样、已结束且缺失结算记录的 UTC 自然日去重。竞拍在实际截止瞬间即计入待交割，冻结积分只累计 HELD 持仓。

凭证访问审计支持全站、报告和操作者三条倒序时间线，未绑定且待销毁的私有资产按创建时间及 UUID 顺序扫描，未完成事件按发布时间及 UUID 顺序分页。后台结构化审计增量接纳任务或发布 UUID、四种任务状态及非负的销毁和重投计数。

### 运维与统计接口

以下路径相对 `/api/v1/admin`。完整类型、可空字段、鉴权方式与 RFC 9457 错误响应见[版本化 OpenAPI 契约](openapi-v1.json)。

| 方法 | 路径 | 查询或操作 |
| --- | --- | --- |
| GET | `/media/jobs` | 按 status、cityCode、assetId 筛选，最近更新的任务在前 |
| POST | `/media/jobs/{jobId}/retry` | 以 reason 重置失败任务，返回更新后的摘要 |
| POST | `/media/jobs/batch-retry` | 重试 jobIds 勾选的失败任务，逐项返回回执 |
| GET | `/media/audit-logs` | 按 assetId、reportId、actorUserId、cityCode、action、granted 和 [from, to) 筛选，最近访问在前 |
| POST | `/media/maintenance/purge-expired` | limit 默认 50、范围 1–200，includeOrphans 默认 true，返回两类实际销毁数及剩余提示 |
| GET | `/media/stats` | 按可选 cityCode 汇总等待、处理中和失败任务、两类待销毁资产、过去 24 小时的拒绝访问 |
| GET | `/system/events/incomplete` | 按 status、eventType、listenerId 精确筛选，最早发布的事件在前 |
| GET | `/system/events/stats` | 未完成、失败、处理中、停滞和过去 24 小时完成量 |
| POST | `/system/events/{publicationId}/resubmit` | 以 reason 重投一条发布，返回最新元数据快照 |
| POST | `/system/events/batch-resubmit` | 重投 publicationIds 勾选的发布记录，逐项返回回执 |
| POST | `/system/events/resubmit-failed` | olderThanSeconds 默认 0、范围 0–86400，返回 matchedCount、resubmittedCount 和 hasMore |
| GET | `/regions/stats` | 城市与行政区总数及启用数 |
| GET | `/listings/stats` | 按可选 cityCode 汇总档案发布、合规、营业状态及已发布专区 |
| GET | `/content/stats` | 按可选 cityCode 汇总生效通知、公告、FAQ 和娱乐内容 |
| GET | `/users/stats` | 账号状态、Telegram 绑定、角色、过去 24 小时注册及邀请资格 |
| GET | `/incentives/stats` | 账户数、可用及冻结积分、活动、任务、历史日榜积压及最近结算日期 |
| GET | `/auctions/stats` | 场次状态、到期待交割场次及仍冻结的持仓积分 |

## 工作台联调与部署

后台先读取管理投影的 `version`，在置顶或强制重置时回传 `expectedVersion`。收到 409 后可用详情接口重新读取当前版本。[OpenAPI 契约](openapi-v1.json)

### 联调接口

以下路径相对 `/api/v1`。审核端需要 REVIEWER 或 ADMIN 以及目标城市授权，管理端需要 ADMIN。写操作均需 SPA CSRF。

| 方法 | 路径 | 联调用途 |
| --- | --- | --- |
| GET | `/review/cities` | 列出可审核的启用城市，按 `sortOrder`、`code` 升序。管理员获得全部启用站点，审核员仅获得数据库已分配且启用的城市，无分配时返回 `[]` |
| GET | `/review/cities/{cityCode}/listings/{listingId}/real-shots/{mediaId}/{variant}` | 预览同城档案的原件或缩略图，`variant` 为 `original` 或 `thumbnail` |
| GET | `/review/cities/{cityCode}/reports/{reportId}/evidences/{assetId}/content` | 预览指定报告的有效私有凭证，返回已处理的 PNG |
| POST | `/me/password` | 提交 `currentPassword`、`newPassword`、`confirmNewPassword`，成功返回 204。当前密码错误返回 400 `BUSINESS_ERROR` |
| POST | `/admin/users/{userId}/password/reset` | 提交 `newPassword`、`expectedVersion`、`reason`，返回实际吊销的 `revokedSessionCount`。管理员修改自己密码须走本人接口 |
| GET | `/admin/reports` | 按 `cityCode`、`reviewStatus`、`complianceStatus`、`listingId`、`hasEvidence`、`pinned`、`page`、`size` 分页，默认全站及全部审核状态，最近投稿在前 |
| GET | `/admin/reports/stats` | 可选 `cityCode`，汇总待审、带凭证待审、已通过、UTC 今日通过决策、已驳回及已撤销合规数 |
| PATCH | `/admin/content/entertainments/{id}/featured` | 提交 `featured` 和 `expectedVersion` 切换精选，保留发布状态与发布时间，返回 `ContentRevision` 并记录审计 |
| PATCH | `/admin/content/announcements/{id}/pin` | 提交 `pinned`、`expectedVersion`，可指定 `pinOrder` 并附 `cityCode` 核对归属。保留发布状态与发布时间，返回新版本并记录审计 |
| GET | `/admin/content/notices/{id}`、`/admin/content/faqs/{id}` | 按标识获取通知或 FAQ 全部编辑字段与当前版本 |
| GET | `/admin/incentives/activities/{id}`、`/admin/incentives/tasks/{id}` | 按标识获取各状态活动或任务的运营详情与当前版本 |

审核城市目录和两条显式城市预览路径均忽略 `X-City-Code`。未包含城市代码的预览路径使用请求城市上下文。浏览器可将显式城市 URL 直接用作 `<img src>` 或 `<video src>`。完整读取返回 200，有效字节范围读取返回 206 和 `Content-Range`，两者均发送 `Cache-Control: no-store`。访问先校验城市授权，再核对对象归属并记录审计。路径城市格式非法返回 400 `INVALID_CITY_CODE`，未获授权返回 403，已获准城市内找不到指定对象返回 404。

报告队列与详情提供 `displayCode`、`stageName`、`anonymous`、`guestSubmission`。批量查询仅选择档案标识与花名，已下架或待重审档案仍可复核。详情还提供凭证核验和授权素材奖励标志、核验时间、公开核验人标签、驳回原因、发布时间与创建时间。管理员统计中，已通过数按审核状态计算，已撤销数按合规状态计算，一份曾通过且后来撤销的报告会计入两项。

`GET /admin/users` 接受可选 `reviewCityCode`，按数据库动态分城反查持有审核员角色的账号。CMS 可为已登记的停用城市预建和编辑草稿，公开浏览仍要求城市启用。停用账号可按原幂等键规则接受人工积分或信誉扣减。

实拍上传先读取 64 字节识别格式。WebM 的 DocType 可晚于前 64 字节，因此使用有长度上限的头部探测窗口。原件与缩略图均使用固定大小的缓冲区写入私有临时文件，完整校验后原子移动。读到首个超限字节即中止并清理本次新文件，返回 413。

### 首名管理员与密码维护

`app.identity.bootstrap-admin.enabled` 默认关闭，激活 `test` Profile 时跳过自动引导。首次生产部署可在外部配置中启用一次性引导，用户名与密码由部署环境或密钥管理系统注入。

```yaml
app:
  identity:
    bootstrap-admin:
      enabled: true
      username: ${FIRST_ADMIN_USERNAME}
      password: ${FIRST_ADMIN_PASSWORD}
```

用户名遵循注册规则。密码至少 8 位，含字母与数字，UTF-8 编码最多 72 字节。显式开启且缺少有效凭据时启动失败。启动器取得 `identity:admin-governance` 事务锁，检查全库 ADMIN 角色；即使唯一管理员已停用，也会跳过创建。只有全库零管理员时才新建持有 MEMBER 和 ADMIN 的账号及其密码摘要。同名普通账号会触发唯一约束，须选择可用用户名。创建成功后可关闭开关并移除引导密钥。

本人改密会刷新凭据更新时间，保留当前请求对应的有效会话，同事务吊销其他活跃设备并推进账号版本。管理员重置会推进目标账号版本、吊销全部活跃设备并写入 `USER_PASSWORD_RESET`。审计详情仅记录 `revokedSessionCount` 和 `version`。

### 同站跨子域的 CORS 配置

`app.cors.allowed-origins` 默认是空列表，适用于同源反向代理。独立前端子域按浏览器的完整源配置，域名及非默认端口必须匹配。生产使用 HTTPS，`dev & !prod` 可使用 HTTP localhost 开发端口。

```yaml
app:
  cors:
    allowed-origins:
      - https://admin.example.org
```

白名单允许携带凭证的 GET、POST、PUT、PATCH、DELETE、OPTIONS，并允许 `Content-Type`、`X-XSRF-TOKEN`、`X-City-Code` 请求头。前端使用 `credentials: "include"` 调用 API，可读取 `X-Request-Id`。独立子域先 GET `/api/v1/public/ping`，从该响应的 `X-XSRF-TOKEN` 头取得配对值，写请求将其原样回传，Cookie 由浏览器随请求发送。登录、注册或退出后重新握手。普通认证请求只恢复已有会话，避免并发加载页面时轮换已取得的 CSRF 值。同源客户端继续读取 `XSRF-TOKEN` Cookie。会话 Cookie 保持 HttpOnly 和原有作用域。
