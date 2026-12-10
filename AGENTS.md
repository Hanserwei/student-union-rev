# AGENTS.md — Student Union 后端工程与编码规范

本文件是 `student-union-backend` 仓库的工程协作与编码规范基线。所有 AI Agent 与开发者在编写、重构或审查代码前，**必须先阅读本文件与 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)**，并严格遵守其中的架构边界、文件拆分、注释与测试规范。

> **核心原则**：代码是写给未来的人类维护者读的，其次才是给编译器和 AI 读的。**严禁**为了“省文件数”将不同职责的类或内部类堆砌在同一个文件中，也**严禁**产出零注释的黑盒代码或复述字面的废话注释。

---

## 一、技术栈与 Spring Boot 4.2 硬性红线

1. **基础运行环境**
   - Java：**25 LTS**，默认开启虚拟线程（`spring.threads.virtual.enabled=true`）。
   - 构建工具：Maven，统一通过仓库内的 `./mvnw` 执行构建与验证。
   - 核心框架：Spring Boot `4.2.0`（Spring Framework 7.1 / Jakarta EE 11 / Servlet 6.1）、Spring Modulith `2.2.0`、Spring Data JDBC、PostgreSQL（开发与测试固定 `19.0`，生产基线 `17/18`）、Flyway、Springdoc OpenAPI `3.2.1`。

2. **严格禁止项（严禁混用 Spring Boot 3.x / 历史旧写法）**
   - ❌ 禁止引入 `spring-boot-starter-web`（必须使用 `spring-boot-starter-webmvc`）或 Undertow（统一使用默认 Tomcat）。
   - ❌ 禁止引入或使用 `com.fasterxml.jackson.*`（统一使用 Jackson 3 的 `tools.jackson.*`）。
   - ❌ 禁止引入 Lombok（统一使用 Java 25 `record`、`sealed class/interface`、清晰的显式构造器与静态工厂方法）。
   - ❌ 禁止使用已移除/弃用的 `@MockBean`、`@SpyBean`、`RestTemplate`、`TestRestTemplate`（统一使用 `@MockitoBean`、`@MockitoSpyBean`、`MockMvc`、`RestTestClient`）。
   - ❌ 禁止只引入 `flyway-core` 替代 `spring-boot-starter-flyway`；禁止开启 `spring.modulith.events.jdbc.schema-initialization.enabled=true`。
   - ❌ 禁止使用 Testcontainers 1.x 坐标或旧包名；Spring Boot 4.2 使用 Testcontainers 2.x（`org.testcontainers:testcontainers-postgresql`、`org.testcontainers:testcontainers-junit-jupiter`，容器类位于 `org.testcontainers.postgresql.PostgreSQLContainer`）。

3. **JSpecify 空安全强制约定**
   - 仓库内**每一个** Java 包（包括新增的子包）都必须拥有 `package-info.java` 并标注 `@org.jspecify.annotations.NullMarked`。
   - 可空的方法或构造器参数、字段、返回值和 record 组件必须在相应类型上显式标注 `@org.jspecify.annotations.Nullable`。
   - **局部变量的根类型禁止标注 JSpecify 的 `@Nullable` 或 `@NonNull`**，包括 `for` 循环变量及 `try-with-resources` 资源变量。在 `@NullMarked` 包中，局部变量本身能否为 null 也由赋值和控制流推断。泛型实参和数组元素仍按实际契约标注，例如 `List<@Nullable String>` 表示元素可空。[JSpecify 局部变量规范](https://jspecify.dev/docs/user-guide/#local-variables)

---

## 二、DDD 与 Spring Modulith 模块边界铁律

1. **模块划分与依赖白名单**
   - `shared` 为 `ApplicationModule.Type.OPEN` 开放模块，仅承载跨业务域的通用领域原语、错误契约与基础设施，**禁止反向依赖任何业务模块**。
   - 8 个业务模块（`region`、`catalog`、`content`、`media`、`identity`、`report`、`incentive`、`auction`）均为封闭模块，依赖白名单以 `docs/ARCHITECTURE.md` 及各模块 `package-info.java` 为准，**严禁未经架构评审私自扩大 `allowedDependencies`**。

2. **业务模块内部分层约定**
   - `<module>` 根包或显式标注 `@NamedInterface("api")` / `@NamedInterface("events")` 的子包：对外公开契约（领域事件、跨模块端口、只读契约 DTO）。
   - `<module>.domain`：聚合根、实体、值对象、领域服务、仓储接口（纯粹领域逻辑，**禁止依赖 Spring Web / Servlet**）。
   - `<module>.application`：用例编排（Command/Query Service）、事务边界、`@ApplicationModuleListener`。
   - `<module>.infrastructure`：Spring Data JDBC 仓储实现、`JdbcClient` CQRS-lite 复杂读模型、外部适配器。
   - `<module>.web`：薄 Controller（`/api/v1/...`）、请求/响应 DTO 及映射器。

3. **Spring Data JDBC 与跨模块协作**
   - 聚合根之间禁止直接对象引用，一律通过 `AggregateReference<T, ID>` 或强类型 `EntityId` 关联。
   - 聚合根使用 `@Version` 实现乐观锁；对预分配 ID 明确区分新建与更新（可空 `@Version` 或 `Persistable.isNew()`）；领域事件通过 `AbstractAggregateRoot` 或 `@DomainEvents` 发布。
   - 复杂检索、筛选、分页走 CQRS-lite：写路径走聚合仓储，读路径直接使用 `JdbcClient` 参数化查询返回投影 DTO。
   - 跨模块写联动优先通过公开领域事件 + `@ApplicationModuleListener` 异步解耦，监听器必须按**至少一次交付（At-Least-Once）**设计幂等去重。

---

## 三、代码组织、类拆分与包设计规范

为避免 AI 代码常见的“把一堆类挤在一个文件里”或“一个包塞进所有基础设施”的问题，必须严格遵守以下拆分规则：

1. **一文件一顶级类型，严禁滥用静态内部类**
   - **禁止**将独立组件、类型转换器（如 JDBC `Converter`）、安全处理器（`AuthenticationEntryPoint` / `AccessDeniedHandler`）、API DTO（如 `PingResponse`、`FieldViolation`）或测试用 `@RestController` 桩类作为内部类堆叠在配置类、工具类或测试类中。
   - **禁止**出现 `import com.studentunion...OuterClass.InnerRecord;` 这种跨文件引用内部类的写法——只要一个类型会被其他文件引用，或属于公开 API / 领域契约的一部分，就必须拆分为独立顶级文件。
   - **允许内部类的唯一例外**：仅在宿主类内部使用、绝不对外暴露、生命周期与宿主类严格绑定的小型私有辅助结构（且不导致宿主类臃肿）。

2. **Spring `@Configuration` 按正交职责拆分**
   - 禁止编写“万能大配置类”。不同基础设施关注点必须独立成配置类：
     - 时间基础设施（`Clock`）独立于 JDBC，归属如 `shared.time.TimeConfig`（因为 Web 错误响应、探针与业务领域均依赖 `Clock`，不应耦合在 `shared.jdbc` 中）。
     - JDBC 审计配置（`@EnableJdbcAuditing`、`DateTimeProvider`、`AuditorAware`）与自定义类型转换（`JdbcCustomConversions`）职责清晰；每个自定义 JDBC 转换器应为独立类（放置于 `shared.jdbc.converter` 等子包），不要全塞成 `JdbcConfig` 的内部类。
     - Spring Security 过滤链配置中，涉及响应序列化或多行逻辑的 401/403 处理器（`AuthenticationEntryPoint`、`AccessDeniedHandler`）应提取为独立具名类，而非嵌套多行 Lambda。

3. **禁止“抽屉包”与“孤立微包”两个极端**
   - 当一个包中的类超过约 6–8 个，或混放超过 2 种以上正交关注点时（例如 `shared.web` 同时包含城市上下文、链路追踪、异常处理、探针），应按内聚职责拆分子包，例如：
     - `shared.web.city`（城市解析、配置属性、上下文持有器、过滤器）
     - `shared.web.trace`（`RequestIdFilter` 及链路 ID 常量）
     - `shared.web.problem`（RFC 9457 `ProblemDetail` 构建、响应写出、`FieldErrorDetail`、`GlobalExceptionHandler`）
     - `shared.web.probe`（系统探针接口与 DTO）
   - 反之，**禁止过度微拆分**：若某个子包仅包含 1 个类，且不承担独立的 Spring Modulith `@NamedInterface` 或包级可见性边界（例如仅放 1 个 `*Reader` 或 1 个 `*View`），应留在内聚的父包中，避免目录跳转疲劳与无意义的 `package-info.java` 膨胀。
   - 同模块内子包之间仍须保持单向无环依赖（例如 `shared.security` 可依赖 `shared.web.problem`，反之禁止）。
   - 每次新增子包，必须同步创建带 `@NullMarked` 和包级 Javadoc 的 `package-info.java`。

4. **Controller 与 DTO 分离（按资源聚合，避免单端点碎片化）**
   - Controller 保持薄层，只负责路由映射、参数校验、权限声明与委派调用。
   - Controller 按**聚合/资源边界**组织（主资源的查询、创建、编辑、状态流转放在同一 Controller，批量操作或导出操作体量较大时可单独拆分），避免为单个小动作建 20–30 行的单端点 Controller。
   - 请求/响应 DTO 定义为独立的顶级 `record`（如放在同包或 `web.dto` 子包），便于在 IDE 中按类名直接定位、复用和生成清晰的 OpenAPI Schema。

5. **可见性保持一致且有意图**
   - `public`：模块对外 API（根包 / `@NamedInterface`）、`shared` 中供跨模块复用的领域原语/异常/工具，以及需要被跨包切片测试 `@Import` 的配置类。
   - package-private（默认）：仅限于当前包内部使用的 Filter、内部实现类、Controller 等。同类组件保持一致，不随意混用。

6. **跨模块统一命名词表**
   - 为降低跨模块切换的心智负担，同类职责优先使用统一后缀，避免新增同义方言（如 `*Administration`、`*Editor`、`*Maintenance`、`*Store` 等）：
     - 应用写服务 / 用例编排：`*Service`（如 `AuctionAdminService`、`ReportReviewService`）。
     - 应用只读门面：`*QueryService`（如 `CatalogQueryService`）。
     - 聚合仓储接口：`*Repository`；CQRS-lite `JdbcClient` 读模型：`*Reader`。
     - Web 入口：`*Controller`；请求/响应载荷：`*Request`、`*Response`（跨层只读投影可用 `*Summary` / `*Detail` / `*View`）。
   - 存量模块在不破坏公共契约的前提下随重构逐步向上述词表收敛。

---

## 四、注释与 Javadoc 规范

注释的核心价值是**降低人类维护者的心智负担**。既要彻底杜绝“全仓无注释”，也要坚决抵制“翻译代码的 AI 废话注释”。

1. **语言约定**
   - Javadoc 与代码注释统一使用**简体中文**；类名、方法名、HTTP 头、状态码、RFC 标准等专有名词保留英文，与 `README.md` 和 `docs/ARCHITECTURE.md` 保持一致。

2. **强制必须编写注释的位置**
   - **所有 `package-info.java`**：必须有包级 Javadoc，阐明该限界上下文或基础设施子包的职责、边界及核心约定。
   - **所有 `public` 类、接口、枚举（含关键枚举常量）、`record`、异常类**：必须有类级 Javadoc，说明领域语义、核心不变式（Invariants）、安全边界或使用约束（例如 `AccessLevel.PRIVATE_REVIEW_EVIDENCE` 的隔离要求、`PageQuery` 的防深分页上限）。
   - **每个 record 的每个组件都必须有字段说明**，包括包私有的请求 DTO 和内部 record。在 record 声明的类级 Javadoc 中，按声明顺序逐项写 `@param 组件名 简体中文说明`，说明业务含义和适用的空值语义、默认值、单位或边界。新增、改名或删除组件时同步更新对应说明。[JDK 25 Javadoc 的 @param 规范](https://docs.oracle.com/en/java/javase/25/docs/specs/javadoc/doc-comment-spec.html#param)
   - **所有 `public` 契约方法、领域服务方法及复杂内部方法**：必须有 Javadoc，交代业务语义、边界条件、返回值含义及 `@throws` 异常说明。
   - **所有“非显而易见 / 反直觉”的架构决策与隐含约束（Why 注释）**：
     - Filter `@Order` 的相对顺序依赖（如 `RequestIdFilter` 必须早于 `CityContextFilter` 和 Spring Security FilterChain，否则错误响应缺少 `X-Request-Id`）。
     - 排除自动配置的原因（如排除 `UserDetailsServiceAutoConfiguration` 避免开发默认密码告警）。
     - Spring Security 关键配置意图（如 `dev & !prod` 防止双 Profile 误曝 Swagger、`DispatcherType.ERROR` 放行原因、`STATELESS` 与 CSRF 策略的权衡、`addFilterBefore` 锚点选择）。
     - 并发与上下文生命周期约束（如 `ThreadLocal` 在虚拟线程下的 `try/finally` 清理要求、不向异步线程隐式透传的契约）。
     - 安全防御性决策（如忽略外部传入 `X-Request-Id` 防止日志注入，或在认证失败时屏蔽底层凭据异常细节）。

3. **严禁的“废话注释”反模式**
   - ❌ 禁止复述方法名或语法字面：如 `// 获取城市代码`、`// 构造方法`、`// 如果为 null 返回 guest`、`// 设置响应头`。
   - ✅ 正确示范：只写 **契约（What is guaranteed）** 和 **动机（Why it is done this way）**。

---

## 五、可读性与领域模型编码风格

1. **拒绝贫血的领域原语**
   - `shared.domain` 与各业务模块的值对象应自带不变式校验（空值优先使用 `Objects.requireNonNull` 或明确异常，避免静默抛出无上下文的 `NullPointerException`）和常用领域查询方法：
     - 如 `CurrentUser` 提供 `isAuthenticated()`、`isGuest()`、`hasRole(ActorRole)`、`hasAnyRole(ActorRole...)`，并在构造器校验合法性（如 `principalId == null` 时仅允许 `GUEST`）。
     - 如 `PageQuery` 提供默认页长与工厂方法；`PageResult` 校验 `items.size() <= totalElements`，并提供 `totalPages()`、`hasNext()`、`isEmpty()` 等派生能力。
     - 如 `CityContextHolder` 提供 `requireCurrentCity()`（抛出明确错误信息），避免调用方裸写 `.orElseThrow()`。

2. **单一事实来源（Single Source of Truth）**
   - 角色名（`ROLE_MEMBER` / `ROLE_REVIEWER` / `ROLE_ADMIN`）应由 `ActorRole` 统一维护（如 `roleName()`、`authority()`、`fromAuthority(String)`），避免在 `SecurityConfig`、`CurrentUserResolver`、测试中多处重复硬编码魔法字符串。
   - 公共 HTTP Header（如 `X-City-Code`、`X-Request-Id`）统一在对应上下文常量类中公开复用。
   - 审计日志的 `module`、`action`、`targetType` 应使用模块内或共享的具名常量/枚举维护，禁止在业务服务中多处散落硬编码裸字符串。
   - CQRS-lite 分页与有界导出查询统一复用 `shared.jdbc.JdbcListQuery`，禁止在同一 `*Reader` 中混用多套手写 `where += ...` 与自定义分页包装。
   - 共享无状态工具对象（如 `AuthenticationTrustResolver`）避免在多个类中重复 `new`。

3. **克制使用 `var`**
   - 仅当右侧表达式能一眼看出精确类型时使用 `var`（例如 `new CityCode("cd")`、`List.of(...)`、显式强转）。
   - 调用方法返回值类型不明显时（如 Repository 查询、`ObjectProvider`、`Optional` 解包、流操作），应**显式写出类型名**，确保在 GitHub PR / Diff 无 IDE 辅助时依然一目了然。

4. **参数可读性、方法粒度与视觉节奏**
   - **杜绝盲猜位次的长参数与多布尔签名**：业务方法参数达到 6 个以上，或包含 2 个及以上相邻 `boolean` / 同类型位置参数时，必须封装为具名命令对象或值对象（如 `ReviewFindings`、`ReportApprovalCommand`），禁止出现 `approve(id, city, actor, true, false, false, null, null, version)` 这类依赖记忆位次的调用。
   - **克制超大扁平 `record`**：组件超过约 12–15 个的详情视图，优先按领域语义拆分为嵌套分组 `record`（若 OpenAPI 契约需保持扁平 JSON，可配合 Jackson 3 `@JsonUnwrapped`）；若保持扁平定义，其工厂装配必须按行展开并按逻辑分组，严禁把 20+ 个实参挤成几行密文。
   - **类内成员固定顺序**：按 `常量 -> 字段 -> 构造器与静态工厂 -> 核心领域行为/公开用例 -> 查询与 Getter -> 私有辅助方法 -> 私有内部 record` 排列；禁止在公开方法之间穿插常量，禁止 getter 与业务行为交替穿插；构造器字段赋值顺序应与参数列表顺序一致。
   - **排版呼吸感与格式化守卫**：
     - 单个方法逻辑尽量控制在 30–40 行以内；多分支分发（如 `GlobalExceptionHandler` 处理多种框架异常）优先拆分为语义清晰的小方法或覆写 `ResponseEntityExceptionHandler` 对应的专用钩子方法，避免冗长的 `if / else if` 链。
     - 单行宽度原则上不超过 120 字符；字段注解独占一行（不写 `@Id private final UUID id;`）；SQL 逗号与操作符两侧保留空格（如 `a.id, a.title`、`status = :status`）；长链式 `.param(...)` 与 `ResultSet` 映射合理换行。
     - 善用空行分隔逻辑阶段（校验 / 核心逻辑 / 持久化与审计；或测试中的 Given / When / Then）；避免把多步 HTTP 链式断言挤在一行里。
     - 提交前运行 `./mvnw spotless:apply` 格式化 Java 源码，使用 `./mvnw spotless:check` 单独校验。Maven 在 `validate` 阶段自动检查。Spotless 从引入守卫前的固定 Git 基线 `813dcf1` 起检查新增或修改的 Java 文件，CI 检出须包含该提交。Eclipse JDT 以 120 列换行，保留手工换行和 SQL 文本块缩进。

5. **异常与 RFC 9457 错误契约**
   - 所有对外错误响应统一输出 `application/problem+json`（RFC 9457 `ProblemDetail`），固定附带扩展字段：`code`、`timestamp`、`traceId`、`fieldErrors`。
   - 对外 `ProblemDetail.detail` 提示文案统一使用**简体中文**，禁止在同一异常处理层中英文混杂。
   - `DomainException` 体系应支持具体业务 `ErrorCode` 与合理的状态码语义（包括 `400` 参数/业务规则错误、`403` 越权、`404` 不存在、`409` 并发乐观锁/状态冲突等），避免所有业务异常写死单一泛化错误码。
   - 5xx 异常必须在服务端日志打印 `traceId` 与完整堆栈，对客户端严格屏蔽堆栈与内部敏感细节。

---

## 六、测试分层、拆分与可读性规范

1. **按关注点拆分测试类，严禁“大杂烩测试类”**
   - 禁止将所有 Web、安全、异常、城市解析测试塞进一个几百行的测试文件中。
   - 按单一被测关注点拆分为清晰、独立的测试类，例如：
     - `CityContextWebTests`（城市头/域名/默认回退/非法值与上下文清理）
     - `SecurityBaselineWebTests`（路由角色矩阵、方法级安全、`RequestAuthenticator`、CSRF 行为）
     - `GlobalExceptionHandlerWebTests`（领域异常、参数校验、约束校验、认证异常、500 脱敏）
     - `SystemHealthControllerTests`（探针契约与 `X-Request-Id` 联动）
   - 多个 Web 切片测试共用的 Stub Controller 与测试请求载荷应独立为测试包内的辅助类（如 `TestEndpointsController`、`TestValidationPayload`），不得塞在业务测试类底部。

2. **一个测试方法只验证一个清晰行为**
   - 禁止在单个 `@Test` 中连续发起 5–9 个不相关请求并混合多种断言（否则前一个失败会掩盖后续场景，且失败定位困难）。
   - 使用 `@Nested` 组织同一主题下的子场景，使用 `@DisplayName("...")` 用中文写清预期行为，使用 `@ParameterizedTest` 覆盖同构多输入用例。
   - 测试方法内部采用清晰的 Given / When / Then 段落空行；重复的 MockMvc + CSRF + JSON 写请求样板优先复用 `shared.web.testsupport` 中的共享测试助手，让测试正文聚焦于业务断言。

3. **四层测试金字塔与命名规范**
   - **架构守卫测试（`ModularityTests`）**：位于根包，不依赖数据库或 Docker；同时执行：
     1. 校验所有声明模块均被正确发现；
     2. 调用 `modules.verify()` 强校验模块边界与无循环依赖；
     3. 调用 `new Documenter(modules).writeDocumentation()` 生成模块依赖文档至 `target/spring-modulith-docs`。
   - **纯单元测试（`*Tests`）**：覆盖 `shared.domain` 值对象、领域模型不变式、解析器等纯逻辑，不启动 Spring 上下文，毫秒级运行。
   - **切片测试（`*WebTests` / `*JdbcTests`）**：使用 Spring Boot 4 细粒度切片注解（`@WebMvcTest`、`@JdbcTest`）与 `@MockitoBean`。
   - **数据库集成测试（`*PersistenceTests`）**：使用 `@Testcontainers(disabledWithoutDocker = true)` + `@Container` + `@ServiceConnection` 启动 PostgreSQL 容器；**必须能由默认的 `./mvnw clean test` 直接发现**（有 Docker 时自动运行验证 Flyway 与 Modulith 持久化，无 Docker 时优雅跳过，不隐藏在冷门 Maven Profile 中导致长期漏测）。

---

## 七、安全、合规与数据库迁移底线

1. **安全底线**
   - 所有权限、归属、地区边界与审核授权必须在服务端独立校验，城市请求头仅作路由上下文，绝不能代替权限检查。
   - `SessionCreationPolicy` 与 CSRF 策略必须逻辑自洽并有清晰文档：若采用无状态 Token 则明确 CSRF 边界；若采用基于 Cookie 的浏览器会话，必须显式配置如 `CookieCsrfTokenRepository` 并验证读写链路，严禁出现“声明 `STATELESS` 却默认依赖 HttpSession 存 CSRF Token”的隐性冲突。
   - 公开/匿名投影执行字段白名单，剥离账号标识、联系方式与审核信息；`PRIVATE_REVIEW_EVIDENCE` 走独立私有存储边界与对象级鉴权；敏感凭据、会话密钥、访问令牌禁止进入响应、事件载荷与日志。

2. **合规审核约束**
   - 涉及人物档案、公开报告与审核凭证的业务模块，必须严格落实**成年主体合规审核约束**（所有档案与报告内容须经合规校验与审核流管控，具体细则记录在 `docs/ARCHITECTURE.md`）。

3. **Flyway 迁移规范**
   - 迁移脚本存放于 `src/main/resources/db/migration/`，命名格式 `V<序号>__<下划线描述>.sql`。
   - 已提交生效的迁移脚本**只增不改**；所有表结构与索引（含 Spring Modulith 事件发布表）一律由 Flyway 显式管理。

---

## 八、任务交付前自检清单（Agent Checklist）

每次完成编码或重构任务、向用户汇报结果前，必须逐项确认：

- [ ] **构建与测试通过**：执行 `./mvnw clean test` 全部通过（无 Docker 时持久化测试优雅跳过，其余架构/单元/切片测试 100% 通过）；`target/spring-modulith-docs` 已正常生成。
- [ ] **无禁用技术栈**：未引入 `spring-boot-starter-web`、`com.fasterxml.jackson.*`、Lombok、`@MockBean`、`RestTemplate`、`TestRestTemplate`。
- [ ] **类与包结构清爽**：无职责杂糅的配置类，无被跨文件引用的内部类，无抽屉包或无边界意义的孤立单类微包，无过度零碎的单端点 Controller，无大杂烩测试类，命名符合统一词表。
- [ ] **可读性与风格守卫**：无多布尔盲传或 6+ 位置参数写用例，超大 `record` 装配清晰分行，类成员顺序规范、SQL 与链式调用排版舒展，对外错误文案统一简体中文，格式化校验通过（如已配置 Spotless）。
- [ ] **空安全完整**：所有新增包均有带 `@NullMarked` 的 `package-info.java`，可空的契约类型已标注 `@Nullable`。逐处检查变更中的局部变量根类型，移除其上的空性注解，保留可空元素的类型标注。
- [ ] **注释到位且克制**：`package-info.java`、所有 `public` 类型与契约方法均有清晰中文 Javadoc。逐个对照变更的 record 声明与类级 `@param`，确认每个组件均有对应的中文说明。关键顺序、安全、并发、排除项均有 Why 注释，无废话注释。
- [ ] **边界未越界**：严格遵守当前阶段边界，未提前偷跑未安排的业务表或业务接口。
