package com.studentunion;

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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"dev", "test"})
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("PostgreSQL 与第一阶段持久化基础设施")
class FlywayAndModulithPersistenceTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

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
                .jsonPath("$.paths['/api/v1/public/ping']").exists();
    }

    @Test
    @DisplayName("Flyway V1 成功建立事件发布表及索引")
    void migratesEventPublicationSchema() {
        assertThat(jdbc.sql("SELECT version FROM flyway_schema_history WHERE success")
                .query(String.class).list()).contains("1");

        assertThat(jdbc.sql("SELECT indexname FROM pg_indexes WHERE tablename = 'event_publication'")
                .query(String.class).list()).contains("event_publication_serialized_event_hash_idx",
                        "event_publication_by_completion_date_idx");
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

        TargetEventPublication incomplete = publications.findIncompletePublicationsByEventAndTargetIdentifier(event, target)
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
