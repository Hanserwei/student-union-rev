package com.studentunion.shared.system;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.shared.web.trace.RequestIdFilter.REQUEST_ID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
@Import(OpsProbeListener.class)
@DisplayName("Modulith 2.2 实际投递、恢复及手工重投审计")
class ModulithEventOpsPersistenceTests {
    private static final String ROOT = "/api/v1/admin/system/events";
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");
    private static final String PRIVATE = "internal-payload-marker";
    private static final String REASON = "{\"reason\":\"恢复投递\"}";
    private static final UUID ADMIN = UUID.randomUUID();

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    ModulithEventOpsService operations;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    MockMvc mvc;
    @Autowired
    ApplicationEventPublisher events;
    @Autowired
    OpsProbeListener listener;
    @Autowired
    TransactionTemplate tx;
    @Autowired
    JsonMapper json;
    @TestBean
    Clock clock;

    static Clock clock() { return Clock.fixed(NOW, ZoneOffset.UTC); }

    @AfterEach
    void clearQueue() {
        jdbc.sql("DELETE FROM event_publication").update();
    }

    @Test
    @DisplayName("队列条件取交集，忽略已完成行，按发布时间、UUID 稳定分页且剥离载荷")
    void metadataOnly() throws Exception {
        UUID first = fixture("FAILED", NOW.minusSeconds(80));
        fixture("FAILED", NOW.minusSeconds(40));
        fixture("PROCESSING", NOW.minusSeconds(160));
        fixture("COMPLETED", NOW.minusSeconds(180));

        mvc.perform(admin(get(ROOT + "/incomplete")).param("eventType", OpsProbeEvent.class.getName())
                .param("listenerId", OpsProbeListener.ID).param("status", "FAILED").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].id").value(first.toString()))
                .andExpect(jsonPath("$.items[0].serializedEvent").doesNotHaveJsonPath())
                .andExpect(content().string(not(containsString(PRIVATE))));
    }

    @Test
    @DisplayName("超过偏移上限的处理中记录不会挤掉最早五条异常，恰好五分钟和重新投递的条目不算停滞")
    void limitsAfterFiltering() {
        jdbc.sql("""
                INSERT INTO event_publication (id, listener_id, event_type, serialized_event, publication_date,
                    status, completion_attempts)
                SELECT gen_random_uuid(), 'busy', 'Event', '{}', ?, 'PROCESSING', 1
                FROM generate_series(1, 10101)
                """).param(Timestamp.from(NOW.minusSeconds(900))).update();
        UUID recent = fixture("RESUBMITTED", NOW.minusSeconds(600));
        jdbc.sql("UPDATE event_publication SET last_resubmission_date = ? WHERE id = ?")
                .params(Timestamp.from(NOW.minusSeconds(20)), recent).update();
        UUID stale = fixture("RESUBMITTED", NOW.minusSeconds(400));
        UUID waiting = fixture("PUBLISHED", NOW.minusSeconds(301));
        fixture("PUBLISHED", NOW.minusSeconds(300));
        UUID first = fixture("FAILED", NOW.minusSeconds(200));
        UUID second = fixture("FAILED", NOW.minusSeconds(100));
        UUID third = fixture("FAILED", NOW.minusSeconds(1));
        fixture("FAILED", NOW);

        PublicationOverview overview = operations.overview();

        assertThat(overview.stats().stalePublishedCount()).isEqualTo(2);
        assertThat(overview.stats().failedCount()).isEqualTo(4);
        assertThat(overview.incidents()).extracting(PublicationMetadata::id)
                .containsExactly(stale, waiting, first, second, third);
    }

    @Test
    @DisplayName("等待期限采用最近一次投递，处理中记录单独计数，最近一天只计成功完成")
    void healthyCounts() throws Exception {
        fixture("FAILED", NOW);
        fixture("PROCESSING", NOW);
        fixture("PUBLISHED", NOW.minusSeconds(301));
        fixture("PUBLISHED", NOW.minusSeconds(300));
        UUID fresh = fixture("RESUBMITTED", NOW.minusSeconds(900));
        jdbc.sql("UPDATE event_publication SET last_resubmission_date=? WHERE id=?")
                .params(Timestamp.from(NOW.minusSeconds(10)), fresh).update();
        fixture("COMPLETED", NOW.minusSeconds(86400));
        fixture("COMPLETED", NOW.minusSeconds(86401));
        fixture("ABANDONED", NOW);

        mvc.perform(admin(get(ROOT + "/stats"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.incompleteCount").value(5)).andExpect(jsonPath("$.failedCount").value(1))
                .andExpect(jsonPath("$.processingCount").value(1)).andExpect(jsonPath("$.stalePublishedCount").value(1))
                .andExpect(jsonPath("$.completedLast24hCount").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING", "COMPLETED", "RESUBMITTED"})
    @DisplayName("正在处理、已完成或已被框架认领的行不重复重投且不记成功审计")
    void rejectsBusy(String state) throws Exception {
        UUID id = fixture(state, NOW);

        mvc.perform(write("/" + id + "/resubmit", REASON)).andExpect(status().isConflict());
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?").param(id.toString())
                .query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("真实监听器从失败中恢复，重投增加尝试数、成功完成并留下同一发布的审计")
    void resubmitSingle() throws Exception {
        var event = new OpsProbeEvent(UUID.randomUUID(), PRIVATE);
        listener.reject(event.id());
        tx.executeWithoutResult(status -> events.publishEvent(event));
        await().atMost(Duration.ofSeconds(10)).until(() -> count("FAILED") == 1);
        UUID id = jdbc.sql("SELECT id FROM event_publication WHERE status='FAILED'").query(UUID.class).single();
        listener.repair(event.id());

        mvc.perform(write("/" + id + "/resubmit", REASON)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString())).andExpect(jsonPath("$.completionAttempts").value(2))
                .andExpect(content().string(not(containsString(PRIVATE))));
        awaitCompleted(id);
        assertThat(listener.delivered(event.id())).isTrue();
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log WHERE actor_user_id=? AND module=?
                AND action=? AND detail_json->>'publicationId'=?
                AND detail_json->>'resubmittedCount'='1' AND reason='恢复投递'
                """)
                .params(ADMIN, SystemAudit.MODULE, SystemAudit.MODULITH_EVENT_RESUBMITTED.code(), id.toString())
                .query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("尚未被监听器领取的发布可按标识重投，首次投递计入尝试次数")
    void resubmitsPublished() throws Exception {
        UUID id = fixture("PUBLISHED", NOW.minusSeconds(60));

        mvc.perform(write("/" + id + "/resubmit", REASON)).andExpect(status().isOk())
                .andExpect(jsonPath("$.completionAttempts").value(2));

        awaitCompleted(id);
    }

    @Test
    @DisplayName("认领后找不到原监听器时发布回到失败状态，已发生的尝试仍计入运维审计")
    void missingListenerAfterClaim() throws Exception {
        UUID id = fixture("PUBLISHED", NOW.minusSeconds(60));
        jdbc.sql("UPDATE event_publication SET listener_id='missing-listener' WHERE id=?").param(id).update();

        mvc.perform(write("/" + id + "/resubmit", REASON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.completionAttempts").value(2))
                .andExpect(content().string(not(containsString(PRIVATE))));

        assertThat(jdbc.sql("""
                SELECT detail_json->>'resubmittedCount' FROM admin_audit_log
                 WHERE action=? AND target_id=?
                """)
                .params(SystemAudit.MODULITH_EVENT_RESUBMITTED.code(), id.toString()).query(String.class).single())
                .isEqualTo("1");
    }

    @Test
    @DisplayName("精准重投隔离不可认领和缺失的发布，只投递并审计所选的合格项")
    void resubmitsSelectedPublications() throws Exception {
        UUID busy = fixture("PROCESSING", NOW);
        UUID claimed = fixture("RESUBMITTED", NOW);
        UUID done = fixture("COMPLETED", NOW);
        UUID corrupt = corruptPublication();
        UUID valid = fixture("FAILED", NOW);
        UUID untouched = fixture("FAILED", NOW);
        String request = json.writeValueAsString(Map.of("reason", "勾选重投",
                "publicationIds", List.of(busy, claimed, done, UUID.randomUUID(), corrupt, valid)));

        String trace = mvc.perform(write("/batch-resubmit", request)).andExpect(status().isOk())
                .andExpect(jsonPath("$.succeededCount").value(1)).andExpect(jsonPath("$.failedCount").value(5))
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[2].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[3].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[4].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[5].status").value("SUCCEEDED"))
                .andExpect(content().string(not(containsString(PRIVATE))))
                .andReturn().getResponse().getHeader(REQUEST_ID_HEADER);

        awaitCompleted(valid);
        assertThat(jdbc.sql("SELECT id FROM event_publication WHERE status='FAILED'").query(UUID.class).list())
                .containsExactlyInAnyOrder(untouched, corrupt);
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE trace_id=? AND action=?")
                .params(trace, SystemAudit.MODULITH_EVENT_RESUBMITTED.code()).query(String.class).list())
                .containsExactly(valid.toString());
    }

    @Test
    @DisplayName("批量重投包含年龄阈值等号，只投递失败集合并按真实接受数记审计")
    void resubmitBatch() throws Exception {
        UUID due = fixture("FAILED", NOW.minusSeconds(60));
        fixture("FAILED", NOW.minusSeconds(59));
        fixture("PROCESSING", NOW.minusSeconds(90));

        mvc.perform(write("/resubmit-failed", "{\"olderThanSeconds\":60,\"reason\":\"年龄边界\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matchedCount").value(1))
                .andExpect(jsonPath("$.resubmittedCount").value(1)).andExpect(jsonPath("$.hasMore").value(false));
        awaitCompleted(due);
        assertThat(count("FAILED")).isOne();
        assertThat(count("PROCESSING")).isOne();
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log WHERE action=:action
                AND detail_json->>'resubmittedCount'='1' AND reason='年龄边界'
                """)
                .param("action", SystemAudit.MODULITH_FAILED_EVENTS_RESUBMITTED.code()).query(Integer.class).single())
                .isOne();
    }

    @Test
    @DisplayName("载荷无法解码时单条返回 409 并保留失败状态")
    void unreadableSingle() throws Exception {
        UUID id = corruptPublication();

        mvc.perform(write("/" + id + "/resubmit", REASON)).andExpect(status().isConflict())
                .andExpect(content().string(not(containsString(PRIVATE))));
        assertThat(jdbc.sql("SELECT completion_attempts FROM event_publication WHERE id=? AND status='FAILED'")
                .param(id).query(Integer.class).single()).isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?").param(id.toString())
                .query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("同批最早的载荷无法解码时仍重投其余发布，并记录准确的实际认领数")
    void unreadableBatch() throws Exception {
        corruptPublication();
        UUID valid = fixture("FAILED", NOW);

        mvc.perform(write("/resubmit-failed", "{\"reason\":\"恢复可读记录\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.matchedCount").value(2)).andExpect(jsonPath("$.resubmittedCount").value(1))
                .andExpect(content().string(not(containsString(PRIVATE))));
        awaitCompleted(valid);
        assertThat(jdbc.sql("SELECT detail_json->>'resubmittedCount' FROM admin_audit_log WHERE reason='恢复可读记录'")
                .query(String.class).single()).isEqualTo("1");
    }

    @Test
    @DisplayName("一百零一条失败记录一次最多重投一百条")
    void capsBatch() throws Exception {
        for (int i = 0; i < 101; i++)
            fixture("FAILED", NOW);

        mvc.perform(write("/resubmit-failed", REASON)).andExpect(status().isOk())
                .andExpect(jsonPath("$.matchedCount").value(100)).andExpect(jsonPath("$.resubmittedCount").value(100))
                .andExpect(jsonPath("$.hasMore").value(true));
        await().atMost(Duration.ofSeconds(20)).until(() -> count("COMPLETED") == 100);
        assertThat(count("FAILED")).isOne();
    }

    @Test
    @DisplayName("候选选中后监听器并发进入 PROCESSING，框架认领与审计成功数一并跳过")
    void workerWinsClaimRace() throws Exception {
        UUID id = fixture("FAILED", NOW);
        try (ExecutorService requests = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Integer> result = tx.execute(status -> {
                // 另一连接先读到已提交的 FAILED，再在短事务认领时等待本事务提交。
                jdbc.sql("UPDATE event_publication SET status='PROCESSING' WHERE id=?").param(id).update();
                Future<Integer> request = requests.submit(() -> {
                    String body = mvc.perform(write("/resubmit-failed", "{\"reason\":\"并发认领\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.matchedCount").value(1))
                            .andReturn().getResponse().getContentAsString();
                    return json.readTree(body).get("resubmittedCount").asInt();
                });
                await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.sql("""
                        SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock'
                        AND query LIKE '%FROM event_publication WHERE id=%FOR UPDATE%')
                        """).query(Boolean.class).single());
                return request;
            });

            assertThat(result.get(10, TimeUnit.SECONDS)).isZero();
        }
        assertThat(count("PROCESSING")).isOne();
        assertThat(jdbc.sql("""
                SELECT detail_json->>'resubmittedCount' FROM admin_audit_log WHERE reason='并发认领'
                """).query(String.class).single()).isEqualTo("0");
    }

    private void awaitCompleted(UUID id) {
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.sql("""
                SELECT count(*) FROM event_publication WHERE id=? AND status='COMPLETED'
                  AND completion_attempts=2 AND completion_date IS NOT NULL
                """).param(id).query(Integer.class).single() == 1);
    }

    private int count(String state) {
        return jdbc.sql("SELECT count(*) FROM event_publication WHERE status=?").param(state).query(Integer.class)
                .single();
    }

    private UUID corruptPublication() {
        UUID id = fixture("FAILED", NOW.minusSeconds(120));
        jdbc.sql("UPDATE event_publication SET serialized_event=? WHERE id=?").params(PRIVATE, id).update();
        return id;
    }

    private UUID fixture(String state, Instant at) {
        UUID id = UUID.randomUUID();
        boolean terminal = "COMPLETED".equals(state) || "ABANDONED".equals(state);
        jdbc.sql("""
                INSERT INTO event_publication(id,listener_id,event_type,serialized_event,publication_date,
                    completion_date,status,completion_attempts,last_resubmission_date) VALUES (?,?,?,?,?,?,?,1,?)
                """).params(id, OpsProbeListener.ID, OpsProbeEvent.class.getName(),
                json.writeValueAsString(new OpsProbeEvent(UUID.randomUUID(), PRIVATE)), Timestamp.from(at),
                terminal ? Timestamp.from(at) : null, state, Timestamp.from(at)).update();
        return id;
    }

    private MockHttpServletRequestBuilder write(String path, String body) throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        return admin(post(ROOT + path)).cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return request.with(user(ADMIN.toString()).roles(ActorRole.ADMIN.roleName()));
    }
}
