# C 端接口联调审查

本文记录实施前的审查基线；当前联调说明与接口快照见 [README](../README.md) 和 [OpenAPI](openapi-v1.json)。

审查日期为 2026-12-03，代码基线为 `main@dda723f`。验收目标是此前在成都、重庆站以游客和登录会员身份实测的页面与操作。当时的结论为：**浏览主链可以开工，全站契约仍需调整，集中在档案与报告字段、邀请收益、榜单状态和奖励规则。** 审核凭证、媒体授权、发言同步和竞拍结算还需完成运行环境验收。

## 验证范围与结果

| 检查 | 结果 |
| --- | --- |
| 构建与数据库 | 通过仓库 Maven Wrapper 运行 `clean test`，接入 Podman 和真实 PostgreSQL 17 容器。615 个测试通过，0 失败、0 错误、0 跳过。架构文档已生成。 |
| 启动与迁移 | 在另一个空的临时 PostgreSQL 17 数据库启动 `dev,seed`，Flyway 成功执行 V1–V9 和开发种子。所有写请求都在该临时库执行。 |
| 运行时 API | 从实际启动的 `/v3/api-docs` 读取 47 个路径、49 个 HTTP 操作，包含 1 个探针。用真实 HTTP 为其中 47 个操作取得 2xx 响应。活动详情、成功领取任务使用额外的活动和可领取进度样本。 |
| 写请求与错误反馈 | 使用 Cookie 和 CSRF 请求头完成注册、密码登录、登出、收藏增删、上传并认领凭证、提交报告、领取任务和积分出价。提交后「我的报告」从 3 条增至 4 条；出价 200 后，可用积分由 2300 减至 2100，冻结增至 200。另验证游客实拍 401、重复领取 409、无对应活动 404。并发出价及到期结算由仓库持久化测试覆盖。 |
| 外部验证边界 | 两个 Telegram 操作有正式路由及本地测试，真实 Bot 授权回站未联测。开发种子使用占位媒体地址，生产 CDN、验证码供应商、统计生产者及调度配置未验收。原站「我的报告」、活动和任务部分验到空态，非空页按本仓实现审查。 |

## 页面覆盖

以下路径省略 `/api/v1` 前缀。各操作的方法、参数和分页形式见 [README](../README.md) 及 [架构文档](ARCHITECTURE.md)。

| 页面 | 可对接接口 | 准备程度 |
| --- | --- | --- |
| 地区弹层、通知和帮助 | `/public/regions`、`/public/regions/current/districts`、`/public/notices/active` | 可联调。城市投影含 `siteDomain` 和 `supportContactUrl`。按真实 Host 验收分城需要部署 `app.city-domains`，默认映射为空。 |
| 车库、搜索、专区 | `/public/listings`、`/filters`、`/suggest`、`/search`（后面三项接在 listings 下），`/public/collections` 及其详情和档案分页 | 可联调。支持行政区、组内 OR/组间 AND、快捷标签、时间/价格排序、候选、命中总数和空态。搜索历史、当前输入和弹层开关可由客户端维护。 |
| 档案详情、收藏、实拍 | `/public/listings/{displayCode}`、`/public/listings/legacy/{cityCode}/{displayCode}`、`/listings/{displayCode}/real-shots`、`/me/favorites`、`/me/favorites/status`、`/me/favorites/{displayCode}` | 读写、登录门槛和星标可联调。资料字段、收藏卡标签和媒体文件权限见下表。 |
| 公告、娱乐、FAQ | `/public/announcements` 及详情、`/public/entertainments` 及详情、`/public/faqs?q=…` | 正文、置顶、推荐位、分类过滤、问答搜索可联调。FAQ 单条分享可用现有 ID 定位，娱乐导航及 FAQ 分类仍有展示差异。 |
| 注册、登录、账号 | `/public/auth/register`、`/public/auth/login`、`/public/auth/telegram/login`、`/me/telegram/bind`、`/me`、`/auth/logout` | 账号密码链路可联调。Telegram 需要实际部署凭据，验证码需要供应商实现。登录或登出后先发安全 GET 刷新 CSRF Cookie，再执行下一次写请求。 |
| 填写、查看报告 | `/public/reports/form-options`、`/public/media/review-evidences`、`/public/listings/{displayCode}/reports`（读、写）、`/public/reports/{reportId}`、`/me/reports` | 游客和会员可提交。已有待审回执、证据一次性认领、公开投影、本人状态与驳回原因。表单字段和发布后续流程见下表。 |
| 我的邀请、徽章、积分 | `/me/invites`、`/me/incentives/summary`、`/badges`、`/points-ledger`（后两项接在 incentives 下） | 可展示邀请码、人数、记录及个人积分与徽章。邀请累计到账额缺失。徽章统一采用信誉阈值 0、5、50、100，前端应直接使用服务器进度。 |
| 活动、任务、排行榜、个人七日走势 | `/me/incentives` 下的 `activities` 与详情、`tasks` 与领取、`leaderboard`、`weekly-ranking` | 读取及领取可联调，发言数、任务进度的生产来源和历史未结算状态仍需补齐。 |
| 拍卖大厅、详情、出价、我的拍卖 | `/auctions`、`/auctions/{auctionId}`、`/auctions/{auctionId}/bids`、`/me/auctions` | 可联调。已有资格判断、差额冻结、最低出价、60 秒内延长 30 秒和累计 300 秒封顶。部署前验证自动结算、退还、资格交付。 |

## 冻结前需处理的契约

| 页面 | 当前行为与影响 | 建议与验收 |
| --- | --- | --- |
| 档案、收藏卡 | 档案响应有年龄、简介、服务描述、认证布尔值和发布时间，缺独立身高、体重等属性及公开认证日期。营业状态只有 OPEN、RESTING，原站还观察到「未知」。联系方式只有 Telegram、微信、QQ。收藏投影缺原站卡片上的分类标签。 | 先确定保留哪些公开属性，再同时扩充档案写模型、表结构及详情/卡片投影。验证日期用可公开的展示字段，避免暴露内部审核员或审核材料。对缺值、未知状态、禁用渠道及同一档案在车库和收藏里的标签分别验收。 [详情 DTO](../src/main/java/com/studentunion/catalog/application/detail/ListingDetailResponse.java) · [V3 结构](../src/main/resources/db/migration/V3__init_catalog_schema.sql) · [收藏投影](../src/main/java/com/studentunion/catalog/PublishedListingCardSummary.java) |
| 报告表单与详情 | 原页可手填并点预设回填。审查时身高、体型、相似度和服务项须匹配固定选项，无独立体重字段；正文至少 10 字，年龄段及两项评分必传。按原页自由文本提交会得到 400。公开详情也缺原页的独立验证时间、公开验证署名。 | 给保留的自由输入项定义类型、长度和单位。让表单配置返回输入类型、必填、限长及推荐值，写入后从详情读回同一份结构化数据。公开署名需独立授权。 [表单校验](../src/main/java/com/studentunion/report/domain/form/ReportContent.java) · [报告详情](../src/main/java/com/studentunion/report/application/view/PublicReportDetail.java) · [V7 结构](../src/main/resources/db/migration/V7__init_report_schema.sql) · [V23 更新](../src/main/resources/db/migration/V23__decouple_age_from_review.sql) 后年龄段为选填文本，核验要求见[当前接口说明](../README.md#会员页和审核联调)。 |
| 邀请页累计收益 | 实测页面同时显示成功邀请数和获得积分。`MyInvites` 返回邀请码、人数和记录，缺实际到账积分。异步奖励及费率变动会使「人数 × 当前奖励」失真。 | 由 incentive 按本人及 `REFERRAL_REWARD` 汇总账本，放入已有激励响应，或提供按来源汇总的会员接口。保持现有模块依赖方向。用已生效未入账、历史不同奖励额两类样本对账。 [邀请 DTO](../src/main/java/com/studentunion/identity/application/profile/MyInvites.java) · [入账监听器](../src/main/java/com/studentunion/incentive/application/reward/RewardEventListener.java) |
| 七日走势及奖励分档 | 历史日期一律输出 SETTLED。即使日结延迟、尚未执行，缺失的结算行也会显示零分已结算。接口缺少周排名弹窗展示的有效奖励分档。原页从第一名到末档为 100/80/65/50/25/15/5，仓库默认前三档为 100/50/20，其他为零。 | 批量读取每日关闭标志，区分未结算、已结算无名次、已到账。把分档和统计时区作为可读契约，前端渲染实际生效配置。原站结算时区未证实。 [七日查询](../src/main/java/com/studentunion/incentive/application/ranking/SpeechRankingQueryService.java) · [日结标记](../src/main/java/com/studentunion/incentive/infrastructure/ranking/SpeechRankingStore.java) · [分档配置](../src/main/java/com/studentunion/incentive/application/ranking/SpeechRankingProperties.java) |
| OpenAPI 交付物 | 实际 OpenAPI 3.1 的 49 个操作都只声明成功响应，无 security scheme 或操作级鉴权声明。比如会员实拍实际可返回 401，重复领任务可返回 409。后端还会返回空的封面或最高价，部分响应 schema 只声明 string/integer。 | 写清 Cookie 认证、CSRF 头及轮换、公共 ProblemDetail 和各操作适用错误码；用含 null、空集合、401/403/409 的样本校验导出的客户端类型。交付版本化的契约快照。 [文档定制](../src/main/java/com/studentunion/shared/web/city/CityHeaderOpenApiConfig.java) · [安全链](../src/main/java/com/studentunion/shared/security/SecurityConfig.java) |

两项较小的契约差异可以与 UI 一起定稿。FAQ 的返回缺少页面可见的分类/关键词标签。娱乐频道只返回精选和普通分页，前端无法从第一页可靠得出当前城市有哪些有效分类；可在频道响应增加分类导航。搜索历史、复制分享链接和弹窗关闭均可由客户端完成。 [FAQ 投影](../src/main/java/com/studentunion/content/application/view/FaqView.java) · [娱乐频道投影](../src/main/java/com/studentunion/content/application/view/editorial/EntertainmentChannel.java)

## 业务闭环与运行条件

1. **审核凭证与报告发布。** 上传及认领已实测。私有存储端口只有写与删，审核端口只给元数据。处理队列只有入队，仓内没有文件处理和过期清理消费者。报告聚合已有通过、驳回和撤销用例，仓内没有审核工作流的生产调用方。补受限的审核工作台或受信任适配器，验证审核员能读本人授权城市和报告的凭证、通过后公开并奖励、驳回后作者可看原因、过期文件会清理。 [凭证接口](../src/main/java/com/studentunion/media/ReviewEvidencePort.java) · [存储端口](../src/main/java/com/studentunion/media/domain/BinaryObjectStorage.java) · [队列](../src/main/java/com/studentunion/media/infrastructure/MediaProcessingQueue.java) · [审核用例](../src/main/java/com/studentunion/report/application/ReportReviews.java)
2. **报告奖励与信誉。** 当前基础奖励 50 分、凭证核验另加 30，默认分别增加 1 点信誉，里程碑按通过第 5/10/20 篇计算。原站 FAQ 说明真实报告基础 200，获准拍摄的实拍或视频可再加 200，按信誉每点 2% 加成、最高 100%，里程碑按信誉每 10 点触发。两套规则即使调到相同基础分也会产生不同账本。若要求复刻，奖励事件应区分私有核验凭证与获准奖励的实拍，明确计分时的信誉快照与里程碑幂等键。若沿用本仓规则，统一 FAQ 与奖励说明。 [奖励配置](../src/main/java/com/studentunion/incentive/application/reward/IncentiveRewardProperties.java) · [入账逻辑](../src/main/java/com/studentunion/incentive/application/reward/RewardEventListener.java)
3. **发言与进度来源。** 全部生产源码中，小时发言同步和任务进度更新只有服务方法，无 Bot、采集作业或业务事件调用。补可信生产者及失败重试，用新会员从零生成一条统计和一次可领取的任务。 [发言同步](../src/main/java/com/studentunion/incentive/application/ranking/SpeechRankingService.java) · [任务进度](../src/main/java/com/studentunion/incentive/application/task/TaskService.java)
4. **到期结算。** 拍卖结算及日榜结算均需显式开启。若部署也无外部驱动，到期拍卖能进入「已结束」列表但积分仍被冻结。用真实部署配置跑一次到期场次，检查中标扣款、其他人退款、资格发放和重复执行结果。 [拍卖调度](../src/main/java/com/studentunion/auction/application/AuctionSettlementScheduler.java) · [日榜调度](../src/main/java/com/studentunion/incentive/application/ranking/SpeechRankingScheduler.java)
5. **注册与会员媒体。** 注册验证码默认关闭，单独开启开关时现有适配器会拒绝所有注册。需接供应商并交付前端所需配置。会员实拍元数据的 GET 已验证鉴权，但返回数据库存储的原图及缩略图 URL。若存储/CDN 已独立鉴权，应以真实资源验证；否则需要私有源站及受控读取或短时签发，验收过期和下架后的访问边界。 [验证码](../src/main/java/com/studentunion/identity/infrastructure/captcha/CaptchaConfig.java) · [媒体读模型](../src/main/java/com/studentunion/catalog/infrastructure/ListingDetails.java)

## 数据库与查询调整

| 对象 | 需要做的决定或修正 |
| --- | --- |
| `listing_media` 封面 | 卡片直接取首个公开媒体的 `coalesce(thumbnail_url, url)`。在隔离库插入一条合法的首位视频、缩略图为空，真实搜索接口的 `coverThumbnailUrl` 返回了 MP4 地址。优先取有封面的媒体，仅图片可使用原图兜底。 [卡片查询](../src/main/java/com/studentunion/catalog/infrastructure/ListingCards.java) |
| `user_favorite` | 同时存城市与档案 ID，缺少校验二者配对的复合外键。可复用 `listing(city_code,id)` 唯一键。个人中心取收藏总数、收藏页翻页都会遍历本人全部收藏，宜用数据库可见性投影做计数与分页。 [V5 迁移](../src/main/resources/db/migration/V5__init_identity_schema.sql) · [收藏查询](../src/main/java/com/studentunion/identity/application/favorite/FavoriteService.java) |
| `media_asset` 与 `report_evidence` | 同一绑定关系分别由资产归属和报告附件关系表示。正常提交在同一事务写入，两处记录各自合法时，现有外键仍无法保证报告 ID 一致。保留认领票据与附件顺序，统一绑定关系，或增加对应复合约束。 [V6 迁移](../src/main/resources/db/migration/V6__init_media_schema.sql) · [V7 迁移](../src/main/resources/db/migration/V7__init_report_schema.sql) |
| `auction_qualification` | 当前仅记录授予结果。实测历史场次要求中标后一小时内联系，逾期作废。如果系统要裁决有效期，需增加领取期限、核销/失效状态和状态回读。如果运营线下裁决，则约定前端只显示授予结果和联系说明。 [V9 迁移](../src/main/resources/db/migration/V9__init_auction_schema.sql) |
| 城市归属与列表上限 | 拍卖和发言统计按全站建模。原站浏览已证实目录分城，拍卖及会员积分是否共享仍待业务决定；仅在确认分城时调整场次、群统计来源和唯一键。拍卖详情目前无上限地返回所有出价，再批量查询全部出价者；详情可返回 Top N、总数，历史明细单独分页。 [拍卖查询](../src/main/java/com/studentunion/auction/infrastructure/AuctionDetailReader.java) · [V8 迁移](../src/main/resources/db/migration/V8__init_incentive_schema.sql) |

保持现有模块边界，用后续 Flyway 版本增量迁移。给存量表补约束前先查错配，涉及额度、信誉和资格的规则需明确生效时间与历史口径。

## 前端开工顺序

1. 可先联调地区、公告、车库搜索与筛选、专区、密码登录、个人基础资料、拍卖大厅与个人记录。这些流程已有真实响应，前端可使用同源开发代理和 Cookie/CSRF 流程。
2. 全站冻结前先定档案与报告字段、奖励规则、邀请收益、周榜状态和失败响应，交付新版 OpenAPI 及包含空值的样例。这样可以一次定下表单、读模型和生成的客户端类型。
3. 开放真实用户前验收报告审核、私有文件与会员媒体、验证码、真实 Telegram 回流、发言来源与到期结算。可用新增报告的一次审核通过、一次日榜结算、一场竞拍结算逐笔对账。
