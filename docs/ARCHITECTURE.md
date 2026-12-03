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

`shared` 是开放模块，供业务模块使用公共原语和基础设施。八个业务模块采用封闭模块，禁止反向依赖、循环依赖和引用其他业务模块的内部包。跨模块读取经对方根包的门面或命名接口进行。使用 `@NamedInterface("api")` 或 `@NamedInterface("events")` 时，在调用方白名单中声明所需的 `模块 :: api` 或 `模块 :: events`。`ModularityTests` 校验全部九个模块均被发现，调用 `ApplicationModules.verify()` 并通过 `Documenter` 生成 `target/spring-modulith-docs`。 [Spring Modulith 模块边界](https://docs.spring.io/spring-modulith/reference/fundamentals.html)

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
- `shared.time.TimeConfig` 提供统一 UTC `Clock`。`shared.jdbc.JdbcAuditingConfig` 使用该时钟和 `CurrentUserResolver` 配置 JDBC 审计，审计人使用已认证主体的标识，匿名和后台操作使用 `system`。`shared.jdbc.JdbcConversionConfig` 注册 `JdbcCustomConversions`，独立转换器位于 `shared.jdbc.converter`，已有 `CityCode` 的双向转换。 [Spring Data JDBC 映射](https://docs.spring.io/spring-data/relational/reference/jdbc/mapping.html)

## 事件发布与幂等

- 跨模块通信优先发布公开事件，由应用层的 `@ApplicationModuleListener` 处理。事件提供稳定的 `eventId` 和 UTC `occurredAt`。事件契约只携带消费者所需的数据。
- Flyway 的 V1 迁移建立 Spring Modulith 2.2 的 PostgreSQL v2 事件发布表。应用关闭 Modulith JDBC 自动建表，并在启动时重新发布未完成的事件。
- 监听器按至少一次交付设计。用事件 ID 和消费者标识作为幂等键，将去重记录与业务写入放在同一事务中。外部调用使用对端支持的幂等键，并为重试保留可追踪状态。
- 监听器独立处理重放。需要顺序约束时，用业务版本或状态转换守卫处理重复和乱序。事件完成记录的保留和清理策略随业务上线制定。 [Spring Modulith 事件发布](https://docs.spring.io/spring-modulith/reference/events.html)

## Web 与安全

- `shared.web.city` 管理城市上下文，依次使用 `X-City-Code`、配置的请求域名映射、`app.default-city`。域名统一按小写处理并移除末尾点号，应用禁用未受信任的代理转发头解析。显式传入格式错误的城市代码返回 HTTP 400。城市值作用于当前 Servlet 分派线程，异步任务显式传递所需城市，异步重新分派由过滤器重新绑定。城市代码属于路由输入，服务端仍须独立校验跨地区访问权限。
- `shared.web.trace.RequestIdFilter` 在城市及安全过滤器之前建立服务端 UUID，异步重新分派复用同一标识。API 错误由 `shared.web.problem` 统一输出 `application/problem+json` 和 RFC 9457。扩展字段包括 `code`、UTC `timestamp`、`traceId` 和 `fieldErrors`。响应头 `X-Request-Id` 与 `traceId` 一致，`instance` 使用 `urn:uuid:<traceId>`。内部异常细节保留在服务端日志，领域状态冲突通过 `ConflictException` 返回 HTTP 409。公开探针及其响应 DTO 位于 `shared.web.probe`。
- `shared.security.SecurityConfig` 集中定义路由和方法级安全。公开接口为 `/api/v1/public/**`、`/actuator/health/**` 和 `/actuator/info`。Swagger UI 和 OpenAPI 文档仅在满足 `dev & !prod` 时放行。管理接口需要 `ROLE_ADMIN`，审核接口需要 `ROLE_REVIEWER` 或 `ROLE_ADMIN`，其余 `/api/v1/**` 需要认证。角色名及权限字符串由 `ActorRole` 统一维护。
- 第一阶段采用 `STATELESS` 安全策略，每次请求独立验证身份。保留浏览器 CSRF 防护，使用 Spring Security 的 `csrf.spa()` 配置 `CookieCsrfTokenRepository.withHttpOnlyFalse()` 和 SPA 请求处理器。客户端通过安全的 GET 请求（例如公开探针）获取 `XSRF-TOKEN` Cookie，提交 POST、PUT、PATCH、DELETE 等请求时将 Cookie 值同时放入 `X-XSRF-TOKEN` 请求头。Cookie 方式保存 CSRF Token，无需创建 HttpSession。CSRF Token 仅用于跨站请求校验。
- `identity` 通过 `AuthPlaceholderSeam` 将不透明 Cookie 对应的有效会话转换成 Spring Security 主体，使用稳定的账号 UUID 和当前角色。缺失、过期、已吊销或停用账号的会话返回空，让公开入口可以继续浏览或重新登录。受保护的资源统一由过滤链返回 401。
- 每次访问在服务端检查角色、资源归属、地区和审核授权。公开及匿名投影执行字段白名单，剥离账号标识、联系方式和审核信息。会员内容需要有效登录。
- `PRIVATE_REVIEW_EVIDENCE` 使用独立的私有存储边界和严格的对象级鉴权。下载前验证当前审核权限，敏感凭证、会话密钥和访问令牌不进入公开响应、事件载荷或服务端日志。

## 成年主体合规审核

- 涉及人物的档案、公开报告及审核凭证必须将所有相关主体的成年资格、内容合法性及必要授权纳入合规审核。主体须已年满 18 周岁并满足适用地区的成年认定要求。年龄不明、核验材料不足、疑似未成年或无法确认合法授权时，禁止通过审核和公开发布。
- 档案与报告的提交、修改、审核通过及公开发布均须执行服务端合规校验。客户端自述年龄和声明只能作为提交材料的一部分，发布以有效的成年资格核验和授权审核结论为前置条件。涉及主体、内容或授权的修改需要重新核验及审核。
- 审核人员按角色及对象权限处理材料，记录可追溯的审核主体、时间和结论。发现资格失效、授权撤回或内容违规时，应停止公开与非必要访问，重新满足合规及审核要求后方可恢复。
- 按必要性最小化收集和保存审核凭证。凭证使用 `PRIVATE_REVIEW_EVIDENCE` 私有存储，读取前校验审核权限、资源归属和地区范围。公开投影只包含经过审核且获准公开的白名单字段，严格剥离身份核验材料、账号标识、联系方式及内部审核信息。

域名映射可通过部署配置提供，键为完整域名，值为城市代码。

```yaml
app:
  default-city: cd
  city-domains:
    cq.example.org: cq
```

## 第二阶段浏览边界

- `RegionQueryPort` 给调用方提供已启用城市和行政区筛选项。档案展示和搜索可以读取已经停用的行政区名称，既有档案继续使用原行政区标识。数据库通过同城复合外键约束档案地址、历史编号和专区手工选入关系。
- `Listing` 聚合拥有公开资料、档位、联系入口、媒体和标签。审核结论要求成年、内容合法、已获授权三项确认，并记录核验人和时间。变更已审资料会触发重新审核，撤销核验会同步下架。公开读模型和 `PublicListingLookup` 统一限制已发布且已核验的档案。
- `listing_contact` 仅保存获准对外展示的渠道名称和 HTTPS 联系入口。私有账号资料及审核凭证归属各自的私有边界。公开详情只提供会员实拍数量，认证端点按档案可见性和媒体级别重新筛选资源。
- 读服务在可重复读事务中取得城市、结果总数、当前页和从属资料。一次响应内的计数与明细来自同一个 PostgreSQL 快照。跨请求的瀑布流采用偏移分页，新增、改价或下架会影响后续请求看到的集合。
- 通知、公告、FAQ 和娱乐文章分别拥有独立的写仓储。通知及公告使用统一 UTC 时钟。公告与娱乐文章的发布时间也是可见性起点。站内档案引用仅保存导航编号，打开目标详情时由车库重新校验可见性。

## 第三阶段账号、凭证与报告

- `identity → catalog` 用于校验收藏目标及批量读取公开卡片。调用方只引用 `catalog` 根包。车库经 `region` 的公开端口批量核对地名与城市启用状态。收藏总数、当前页和关联档案卡片均以当前可见性为准。
- 服务端仅保存会话、Telegram 注册回流令牌和凭证认领令牌的 SHA-256 摘要。普通登录失败使用统一的 401 响应。Telegram Login Widget 验证原始字段的 HMAC 和授权时效，再通过唯一约束防重放。注册、绑定及邀请生效共享事务。签名字段与算法见 [Telegram Login Widget](https://core.telegram.org/widgets/login-legacy)。
- 上传审核凭证会登记私有资产、待处理任务及访问审计。存储键由服务端生成。报告提交与凭证归属绑定共享数据库事务，绑定须核对访问级别、城市、上传者及一次性认领令牌。审核元数据读取还须匹配报告归属和审核授权，拒绝访问的审计记录独立提交。
- 报告聚合的初始状态为待审，成年区间来自服务端表单字典。审核通过时必须确认成年资格、合法内容及授权，单独记录凭证核验结果。公开列表与详情要求报告和档案同时公开且合规。匿名及游客的公开投影剥离作者字段，实名展示仅使用公开昵称与头像，驳回原因限作者本人及授权审核用例。
- 报告审核和私有凭证读取共用服务端城市授权。`app.review.reviewer-cities[审核员UUID][0]=cd` 将该审核员授权到成都。管理员可跨城处理，读取具体对象时仍按城市及报告标识收窄范围。
- 邀请首次生效及报告首次通过分别发布 `ReferralQualifiedEvent` 和 `ReportApprovedEvent`。Spring Modulith 在生产者事务内登记投递记录，提交后交由 `incentive` 的异步监听器发奖。身份与审核的持久化测试使用实际订阅者验证发布与业务写入的事务边界。

## 第四阶段会员激励与积分竞拍

### 奖励入账与徽章

`incentive` 按会员锁定账户，分别向 `points_ledger` 和 `reputation_event` 追加分录，再以聚合版本更新余额。流水记录增减额、变动后余额、发生时间和业务幂等键。两本流水共用全局幂等键登记表 `incentive_journal_key`。只有成功插入的分录才登记键，数据库拒绝修改或删除已有分录。首次读取无账户会员时返回零余额。汇总中的总积分等于可用加冻结，徽章页与头部进度共用信誉阈值 0、5、50、100，满级时 `nextBadge` 为空。

| 业务事实 | 默认积分 | 默认信誉 | 入账条件 |
| --- | ---: | ---: | --- |
| 邀请生效 | 100 | 0 | 归属邀请人，每个邀请关系一次 |
| 报告通过 | 200 + 信誉加成 | 0 | 作者有站内账号，每篇一次 |
| 报告凭证通过核验 | 0 | 1 | 审核员确认私有体验证明有效 |
| 获准实拍奖励 | 200 | 0 | 审核员单独确认符合素材奖励条件 |
| 信誉里程碑 | 门槛值 × 100 | 0 | 首次跨过 10、20…100 各档，历史余额不触发追溯重算 |

基础分按记账前的信誉每点加成 2%，最高 100%，四舍五入取整。凭证核验与授权素材奖励是两个独立事实。`app.incentive.rewards` 支持配置 `referral-points`、`report-base-points`、`authorized-media-points`、`verified-report-reputation`。原有篇数里程碑及凭证积分配置在升级后由上述规则取代，部署方应核对自定义配置。原有分录保留不动。升级前尚未入账的事件在首次成功处理时使用新规则，旧版本发出的事件缺少素材奖励标志时按 false 读取。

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

### 新增会员 API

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

### 联调扩展和迁移

- V10 为档案增加可公开的身高、体重、罩杯和认证日期，扩展状态与渠道，补充 FAQ 元数据。收藏表使用同城复合外键，计数与分页使用 catalog 公开可见性投影。会员实拍由受保护文件接口交付。升级时需迁移旧文件和关闭原公网源站。
- V11 补充报告体重、授权媒体奖励与公开核验信息，并通过复合外键约束凭证实际归属。已发布前端只读取经审核的公开属性。授权范围内的审核员通过独立端点读取去除元数据的预览，后台按保留期销毁文件。
- V12 保留历史奖励分类，扩展账本新业务类型。发言和任务采集由管理接口接收可信输入；会员端只读本人进度或领取已达标奖励。拍卖详情只取 Top 10，分页明细使用场内唯一出价金额作游标。
- V10 会纠正能定位到档案的错城收藏。升级前应核查孤立收藏和凭证绑定错配，按实际归属修复；新增约束会阻止仍有错配的数据库启动。

## 管理端第一阶段（Phase B1）

### 城市范围与版本

管理端沿用会话 Cookie 与 SPA CSRF。管理员在地区、车库和 CMS 列表中使用显式查询参数 `cityCode`，省略时查询全站。创建站点、档案、专区及分城稿件时，城市由路径或请求体指定。全站内容以空城市表示。管理端过滤器跳过城市头解析，因此浏览器上一次访问 C 端时留下的 `X-City-Code` 无法改变写入目标。针对既有资源的快捷操作由路径中的唯一标识定位，审计城市取自该对象。档案快捷操作可同时提交显式城市，查询参数和请求体同时提供时须一致，否则返回 400。指定的城市与对象归属不符时返回 404。专区发布与报告置顶也可在请求体中声明目标城市。

审核端通过城市上下文选择工作站点。每次访问队列、数量、详情、决策或文件时，`ReviewCityAuthorizer` 根据当前角色与已启用站点判断权限。管理员的范围是所有启用站点。审核员的范围是 `app.review.reviewer-cities` 和可选 `ReviewerCityGrantLookup` 的并集，再与启用站点取交集。动态分配启用后可逐步移除静态分配。无城市授权返回 403，已获准进入站点但对象或媒体不属于该范围返回 404。地区模块实现共享的站点目录端口，授权决策经同一套策略服务于档案、报告及私有审核凭证。

列表、详情及新写入结果提供 `version`。客户端更新、删除或转换状态时提交 `expectedVersion`。预检过时或仓储保存时遇到并发更新均返回 409 `CONFLICT`。创建请求可省略版本或传零，重复唯一键由数据库拒绝。旧版报告的通过、驳回和撤销请求仍可省略版本，服务端保存时执行乐观锁检查。新版工作台应回传审核时读到的版本，防止操作针对已变化的材料。

### 审计与私有素材

V13 建立 `admin_audit_log`。应用服务在业务事务内追加操作者 UUID、当时角色、目标、城市、原因、UTC 时间与服务端请求标识。可使用响应头 `X-Request-Id` 对照审计的 `traceId`。结构化详情仅接纳已定义的版本、状态、审核标志和 UUID。报告审核决策流水与通用审计在同一事务提交，失败或回滚的操作不会产生成功记录。PostgreSQL 触发器对历史行的 UPDATE 和 DELETE 返回 SQLSTATE `23514`。全站、目标及操作者时间线分别使用独立索引，检索按发生时间和 UUID 倒序分页，时间边界为 `[from, to)`。

会员实拍原件位于 `app.catalog.member-media-root` 下的服务端 UUID 目录。签名检测允许 JPEG、PNG、WebP、GIF 图片和 MP4、WebM 视频，缩略图只接受图片。默认图片上限为 10 MB、视频为 50 MB，应用配置分别为 `app.catalog.member-image-limit` 和 `app.catalog.member-video-limit`。Servlet 单文件及请求总上限可通过 `APP_MULTIPART_MAX_FILE_SIZE` 和 `APP_MEDIA_MAX_REQUEST_SIZE` 调整。上传使用临时文件与原子移动，数据库回滚后清理新文件。删除操作在数据库提交后清理原件和缩略图。

审核员可在发布前预览所属城市档案的会员实拍，响应带 `Cache-Control: no-store`。增删实拍、整包修订及改号均使原核验结论失效。核验需要成年、合法及发布授权三项人工确认，发布仍需单独提交。营业状态可独立修改。撤销核验立即撤下公开档案，已发布报告则从 C 端公开报告查询中消失。标签运营在写入编码、名称和说明时检查低龄语义。专区手工选入在保存前逐项验证档案的所属城市。

### HTTP 接口清单

以下路径相对 `/api/v1`。表内同一行的多个动作均为独立 HTTP 操作。可从版本化 OpenAPI 快照读取完整请求与响应字段。[OpenAPI 契约](openapi-v1.json)

| 资源 | 路径与方法 |
| --- | --- |
| 操作审计 | `GET /admin/audit-logs`，按操作者、模块、动作、目标类型、目标 ID、城市、起止时间分页 |
| 城市站点 | `GET`、`POST /admin/regions/cities`，`PUT /admin/regions/cities/{cityCode}`，`PATCH /admin/regions/cities/{cityCode}/status` |
| 行政区 | `GET`、`POST /admin/regions/cities/{cityCode}/districts`，`PUT /admin/regions/cities/{cityCode}/districts/{districtId}` |
| 档案资料 | `GET`、`POST /admin/listings`，`GET`、`PUT /admin/listings/{listingId}` |
| 档案运营 | 在 `/admin/listings/{listingId}` 下使用 `PATCH /availability`，`POST /rename`、`/aliases`、`/publish`、`/unpublish`，以及 `DELETE /aliases/{aliasCode}` |
| 会员实拍 | `POST /admin/listings/{listingId}/real-shots` 使用 multipart，`DELETE /admin/listings/{listingId}/real-shots/{mediaId}` 以查询参数传版本 |
| 标签字典 | `GET`、`POST /admin/tag-groups`，`PUT /admin/tag-groups/{groupId}`，`POST /admin/tags`，`PUT /admin/tags/{tagId}` |
| 专区 | `GET`、`POST /admin/collections`，`GET`、`PUT /admin/collections/{collectionId}`，`POST /admin/collections/{collectionId}/publish` 或 `/unpublish` |
| 档案审核 | `GET /review/listings`、`/review/listings/stats`、`/review/listings/{listingId}`，`POST /review/listings/{listingId}/verify` 或 `/revoke` |
| 审核素材预览 | `GET /review/listings/{listingId}/real-shots/{mediaId}/{variant}`，变体为 `original` 或 `thumbnail` |
| 通知条 | `GET`、`POST /admin/content/notices`，`PUT /admin/content/notices/{id}`，`PATCH /admin/content/notices/{id}/status` |
| 公告与娱乐文章 | 在 `/admin/content/announcements` 和 `/admin/content/entertainments` 下分别提供集合 `GET`、`POST`，详情 `GET`、`PUT /{id}`，以及 `POST /{id}/publish`、`/{id}/unpublish` |
| FAQ | `GET`、`POST /admin/content/faqs`，`PUT /admin/content/faqs/{id}`，`POST /admin/content/faqs/{id}/publish` 或 `/unpublish` |
| 报告工作台 | `GET /review/reports`、`/review/reports/stats`、`/review/reports/{id}`、`/review/reports/{id}/events`，`POST /review/reports/{id}/approve`、`/reject`、`/revoke` |
| 报告置顶 | `PATCH /admin/reports/{id}/pin`，仅已通过且合规有效的报告可变更置顶状态 |

档案队列默认待核验，报告队列默认待审核。报告队列可按审核状态（含 `ALL`）、合规状态、档案、凭证及置顶标志筛选。当日通过量按 UTC 自然日内的通过决策计数，历史事件按发生时间正序返回。CMS 沿用 CommonMark 正文和 HTTPS 外链校验。公告、娱乐文章的未来发布时间是公开读取的生效起点，FAQ 编辑时间由服务端时钟给出。
