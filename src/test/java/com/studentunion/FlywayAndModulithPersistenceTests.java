package com.studentunion;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.convert.ConversionService;
import org.springframework.data.jdbc.core.convert.JdbcConverter;
import org.springframework.data.relational.auditing.RelationalAuditingCallback;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.core.EventPublicationRepository;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.assertj.core.api.Assertions.assertThat;

// 先注册容器扩展，让 Spring 在数据库仍在线时完成 Modulith 的关闭查询。
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"dev", "test"})
@DisplayName("PostgreSQL、Flyway 与 Modulith 持久化基础设施")
class FlywayAndModulithPersistenceTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    EventPublicationRepository publications;

    @Autowired
    JdbcConverter converter;

    @Autowired
    RelationalAuditingCallback auditing;

    @Autowired
    Clock clock;

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("真实 Servlet 服务公开探针可使用路由城市")
    void exposesPing() {
        client().get().uri("/api/v1/public/ping").header(CITY_HEADER, "cq").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.service").isEqualTo("student-union-backend")
                .jsonPath("$.cityCode").isEqualTo("cq");
    }

    @Test
    @DisplayName("真实数据库连接建立后 Actuator 健康状态为 UP")
    void exposesHealth() {
        client().get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    @DisplayName("公开 Actuator info 端点")
    void exposesInfo() {
        client().get().uri("/actuator/info").exchange()
                .expectStatus().isOk();
    }

    @Test
    @DisplayName("dev 环境公开包含探针的 OpenAPI 文档")
    void exposesDevelopmentApiDocs() {
        client().get().uri("/v3/api-docs").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.paths['/api/v1/public/ping']").exists()
                .jsonPath("$.paths['/api/v1/public/listings'].parameters[0].name").isEqualTo(CITY_HEADER);
    }

    @Test
    @DisplayName("交付快照与运行中开发实例的全部 API 路径、请求和响应模型一致")
    void matchesVersionedContract() {
        JsonMapper json = JsonMapper.builder().build();
        JsonNode expected = json.readTree(Path.of("docs", "openapi-v1.json").toFile());
        byte[] body = client().get().uri("/v3/api-docs").exchange().expectStatus().isOk()
                .expectBody().returnResult().getResponseBody();
        JsonNode actual = json.readTree(body);

        assertThat(actual).isEqualTo(expected);
    }

    @Test
    @DisplayName("OpenAPI 中会员写请求同时声明会话、CSRF 以及可恢复的冲突响应")
    void documentsMemberWrites() {
        String operation = "$.paths['/api/v1/auctions/{auctionId}/bids'].post";
        client().get().uri("/v3/api-docs").exchange().expectStatus().isOk().expectBody()
                .jsonPath("$.components.securitySchemes.MemberSession.in").isEqualTo("cookie")
                .jsonPath("$.components.securitySchemes.SpaCsrf.name").isEqualTo("X-XSRF-TOKEN")
                .jsonPath(operation + ".security[0].MemberSession").isArray()
                .jsonPath(operation + ".security[0].SpaCsrf").isArray()
                .jsonPath(operation + ".responses['409'].content['application/problem+json'].schema['$ref']")
                .isEqualTo("#/components/schemas/ApiProblem");
    }

    @Test
    @DisplayName("后台上传声明 409 与 413，后台列表不声明隐式城市头")
    void documentsAdminWrites() {
        String upload = "$.paths['/api/v1/admin/listings/{listingId}/real-shots'].post.responses";
        client().get().uri("/v3/api-docs").exchange().expectStatus().isOk().expectBody()
                .jsonPath(upload + "['409']").exists()
                .jsonPath(upload + "['413']").exists()
                .jsonPath("$.paths['/api/v1/admin/audit-logs'].parameters").doesNotExist();
    }

    @Test
    @DisplayName("运维契约声明 SPA 写鉴权，私有任务与事件回执只引用元数据投影")
    void documentsOperations() {
        String retry = "$.paths['/api/v1/admin/media/jobs/{jobId}/retry'].post";
        String resubmit = "$.paths['/api/v1/admin/system/events/{publicationId}/resubmit'].post";
        String result = ".responses['200'].content['application/json'].schema['$ref']";

        client().get().uri("/v3/api-docs").exchange().expectStatus().isOk().expectBody()
                .jsonPath(retry + ".security[0].MemberSession").isArray()
                .jsonPath(retry + ".security[0].SpaCsrf").isArray()
                .jsonPath(retry + result).isEqualTo("#/components/schemas/MediaJobSummary")
                .jsonPath("$.components.schemas.MediaJobSummary.properties.objectKey").doesNotExist()
                .jsonPath("$.components.schemas.MediaJobSummary.properties.claimTokenHash").doesNotExist()
                .jsonPath(resubmit + ".security[0].SpaCsrf").isArray()
                .jsonPath(resubmit + result).isEqualTo("#/components/schemas/PublicationMetadata")
                .jsonPath("$.components.schemas.PublicationMetadata.properties.serializedEvent").doesNotExist();
    }

    @Test
    @DisplayName("空的最高出价与公开封面通过 OpenAPI 3.1 null 联合类型表示")
    void documentsNullableProperties() {
        client().get().uri("/v3/api-docs").exchange().expectStatus().isOk().expectBody()
                .jsonPath("$.components.schemas.AuctionCard.properties.highestBidAmount.anyOf[1].type")
                .isEqualTo("null")
                .jsonPath("$.components.schemas.AuctionCard.properties.coverUrl.anyOf[1].type").isEqualTo("null");
    }

    @Test
    @DisplayName("V21 基线不变，V22 扩展交互状态和发言归档")
    void migratesBotTables() {
        assertThat(jdbc.sql("""
                SELECT script FROM flyway_schema_history WHERE version = '21' AND success
                """).query(String.class).list()).containsExactly("V21__init_telegram_bot_state.sql");
        assertThat(jdbc.sql("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = current_schema() AND starts_with(table_name, 'telegram_bot_')
                """).query(String.class).list()).containsExactlyInAnyOrder(
                "telegram_bot_speech_counter", "telegram_bot_callback_action", "telegram_bot_conversation",
                "telegram_bot_alert_state", "telegram_bot_polling_cursor", "telegram_bot_group_receipt",
                "telegram_bot_update_receipt", "telegram_bot_delivery", "telegram_bot_notified_event",
                "telegram_bot_adjustment_key");
        assertThat(jdbc.sql("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'telegram_bot_speech_counter'
                """).query(String.class).list()).containsExactlyInAnyOrder(
                "stat_date", "telegram_user_id", "message_count", "last_message_at", "synced_count", "synced_at",
                "finalized_at");
    }

    @Test
    @DisplayName("V1 至 V28 顺序执行并建立业务、任务与运维索引")
    void migratesEventPublicationSchema() {
        assertThat(jdbc
                .sql("SELECT version FROM flyway_schema_history WHERE success AND type = 'SQL' ORDER BY installed_rank")
                .query(String.class).list()).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10",
                        "11", "12", "13", "14", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24", "25", "26",
                        "27", "28");

        assertThat(jdbc.sql("SELECT indexname FROM pg_indexes WHERE schemaname = current_schema()")
                .query(String.class).list()).contains("transfer_job_creator_idx", "transfer_job_status_idx",
                        "transfer_job_created_idx", "telegram_bot_speech_pending_idx",
                        "telegram_bot_callback_expiry_idx", "telegram_bot_conversation_expiry_idx",
                        "event_publication_serialized_event_hash_idx",
                        "event_publication_by_completion_date_idx", "district_city_enabled_order_idx",
                        "listing_city_district_time_idx", "listing_city_price_idx", "listing_tag_reverse_idx",
                        "site_notice_active_idx", "announcement_feed_idx", "faq_public_idx",
                        "entertainment_channel_idx",
                        "user_account_username_lower_idx", "user_session_validity_idx", "user_favorite_recent_idx",
                        "user_referral_status_idx", "reviewer_city_grant_city_user_idx", "media_asset_owner_idx",
                        "media_asset_processing_idx",
                        "media_asset_orphan_idx", "report_public_listing_idx", "report_author_idx",
                        "points_ledger_user_time_idx", "reputation_event_user_time_idx", "speech_daily_stat_order_idx",
                        "speech_daily_stat_counter_idx",
                        "speech_daily_ranking_user_idx", "auction_session_due_idx", "auction_bid_board_idx",
                        "auction_participant_state_idx", "admin_audit_time_idx", "admin_audit_target_idx",
                        "admin_audit_actor_idx",
                        "media_access_audit_time_idx", "media_access_audit_report_time_idx",
                        "media_access_audit_actor_time_idx",
                        "media_asset_orphan_purge_idx", "event_publication_incomplete_time_idx");
    }

    @Test
    @DisplayName("后台会员视图只提供检索与参榜资格字段，数据库拒绝通过视图写入")
    void readOnlyMemberDirectory() {
        assertThat(jdbc.sql("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema=current_schema() AND table_name='identity_admin_member_directory'
                ORDER BY ordinal_position
                """).query(String.class).list()).containsExactly("user_id", "username", "display_name",
                "active_telegram_member");
        assertThat(jdbc.sql("""
                SELECT is_updatable FROM information_schema.views
                WHERE table_schema=current_schema() AND table_name='identity_admin_member_directory'
                """).query(String.class).single()).isEqualTo("NO");
    }

    @Test
    @DisplayName("开发与测试组合 Profile 的业务表不包含种子资料")
    void keepsSeedOutOfNormalMigrations() {
        assertThat(jdbc.sql("SELECT count(*) FROM city").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM listing").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM user_account").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM report").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM incentive_account").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM auction_session").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT required_reputation FROM badge_definition ORDER BY tier_level")
                .query(Long.class).list()).containsExactly(0L, 5L, 50L, 100L);
    }

    @Test
    @Transactional
    @DisplayName("Modulith v2 事件经历发布、处理、失败重投及完成的持久化流转")
    void persistsEventPublicationLifecycle() {
        Instant now = Instant.parse("2026-01-02T03:04:05Z");
        PersistenceProbeEvent event = new PersistenceProbeEvent(UUID.randomUUID(), now);
        PublicationTargetIdentifier target = PublicationTargetIdentifier.of("test-listener");
        TargetEventPublication publication = publications.create(TargetEventPublication.of(event, target, now));
        UUID id = publication.getIdentifier();

        TargetEventPublication incomplete = publications
                .findIncompletePublicationsByEventAndTargetIdentifier(event, target)
                .orElseThrow();
        assertThat(incomplete.getEvent()).isEqualTo(event);
        assertThat(incomplete.getStatus()).isEqualTo(Status.PUBLISHED);
        assertThat(incomplete.getCompletionAttempts()).isOne();
        assertThat(incomplete.getLastResubmissionDate()).isEqualTo(now);
        assertStoredStatus(id, Status.PUBLISHED);

        publications.markProcessing(id);
        assertStoredStatus(id, Status.PROCESSING);
        publications.markFailed(id);
        assertStoredStatus(id, Status.FAILED);
        Instant resubmittedAt = now.plusSeconds(1);
        assertThat(publications.markResubmitted(id, resubmittedAt)).isTrue();
        TargetEventPublication resubmitted = publications
                .findIncompletePublicationsByEventAndTargetIdentifier(event, target).orElseThrow();
        assertThat(resubmitted.getStatus()).isEqualTo(Status.RESUBMITTED);
        assertThat(resubmitted.getCompletionAttempts()).isEqualTo(2);
        assertThat(resubmitted.getLastResubmissionDate()).isEqualTo(resubmittedAt);
        assertStoredStatus(id, Status.RESUBMITTED);

        publications.markProcessing(id);
        Instant completedAt = now.plusSeconds(2);
        publications.markCompleted(id, completedAt);
        assertStoredStatus(id, Status.COMPLETED);
        assertThat(publications.findIncompletePublicationsByEventAndTargetIdentifier(event, target)).isEmpty();
        assertThat(publications.findCompletedPublications())
                .anySatisfy(completed -> {
                    assertThat(completed.getIdentifier()).isEqualTo(id);
                    assertThat(completed.getCompletionDate()).contains(completedAt);
                });
    }

    @Test
    @DisplayName("JDBC 转换服务注册城市代码双向转换")
    void registersCityCodeConversions() {
        ConversionService conversions = converter.getConversionService();

        assertThat(conversions.convert("cq", CityCode.class)).isEqualTo(new CityCode("cq"));
        assertThat(conversions.convert(new CityCode("cd"), String.class)).isEqualTo("cd");
    }

    @Test
    @DisplayName("实际 JDBC 审计回调使用 system 主体及 UTC 时钟填充创建信息")
    void auditsAnonymousCreation() {
        Instant before = clock.instant();
        AuditingProbe audited = auditNewEntity();
        Instant after = clock.instant();

        assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
        assertThat(audited.createdBy()).isEqualTo("system");
        assertThat(audited.modifiedBy()).isEqualTo("system");
        assertThat(audited.createdAt()).isBetween(before, after);
        assertThat(audited.modifiedAt()).isEqualTo(audited.createdAt());
    }

    @Test
    @DisplayName("已认证操作使用服务端主体标识记录 JDBC 审计信息")
    void auditsAuthenticatedCreation() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("verified-member", null,
                        List.of(new SimpleGrantedAuthority(ActorRole.MEMBER.authority()))));

        AuditingProbe audited = auditNewEntity();

        assertThat(audited.createdBy()).isEqualTo("verified-member");
        assertThat(audited.modifiedBy()).isEqualTo("verified-member");
    }

    private RestTestClient client() {
        return RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    private void assertStoredStatus(UUID id, Status expected) {
        assertThat(jdbc.sql("SELECT status FROM event_publication WHERE id = :id")
                .param("id", id).query(String.class).single()).isEqualTo(expected.name());
    }

    /**
     * 以纯测试对象触发 JDBC 注册的 BeforeConvert 审计回调，无需引入额外的表结构。
     */
    private AuditingProbe auditNewEntity() {
        converter.getMappingContext().getRequiredPersistentEntity(AuditingProbe.class);
        return (AuditingProbe) auditing.onBeforeConvert(new AuditingProbe(null, null, null, null, null));
    }
}
