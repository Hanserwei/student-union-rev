package com.studentunion.incentive.persistence.operations;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutorService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.incentive.application.operations.ActivityAdminService;
import com.studentunion.incentive.application.operations.BadgeAdminService;
import com.studentunion.incentive.application.operations.TaskAdminService;
import com.studentunion.incentive.application.operations.TaskSettings;
import com.studentunion.incentive.application.operations.view.AdminTask;
import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.incentive.domain.activity.ActivityContent;
import com.studentunion.incentive.domain.activity.ActivityPublication;
import com.studentunion.incentive.domain.badge.BadgeRevision;
import com.studentunion.incentive.domain.task.TaskRule;
import com.studentunion.incentive.infrastructure.operations.IncentiveConfigReader;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext
@WithMockUser(username = "00000000-0000-0000-0000-000000000124", roles = "ADMIN")
@DisplayName("激励运营配置与版本")
class IncentiveConfigPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    @Autowired
    ActivityAdminService activities;
    @Autowired
    TaskAdminService tasks;
    @Autowired
    BadgeAdminService badges;
    @Autowired
    IncentiveConfigReader reader;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    MockMvc mvc;

    @Test
    @DisplayName("活动按草稿、发布、归档推进，旧页面无法覆盖归档状态")
    void activityLifecycle() {
        ActivityContent content = new ActivityContent("竞赛", "摘要", "内容", "https://example.org/cover", START,
                START.plusSeconds(3600));
        IncentiveConfigRevision drafted = activities.create(content, 0);
        UUID id = UUID.fromString(drafted.id());
        assertThat(reader.activities(ActivityPublication.DRAFT, PageQuery.of(0)).items())
                .filteredOn(row -> row.id().equals(id)).singleElement()
                .satisfies(row -> assertThat(row.startsAt()).isEqualTo(START));

        IncentiveConfigRevision edited = activities.revise(id, drafted.version(), new ActivityContent("新标题",
                content.summary(), content.body(), null, START, content.endsAt()), 1);
        IncentiveConfigRevision published = activities.publish(id, edited.version());
        activities.archive(id, published.version());

        assertThat(reader.activities(ActivityPublication.ARCHIVED, PageQuery.of(0)).items()).singleElement()
                .satisfies(row -> assertThat(row.title()).isEqualTo("新标题"));
        assertThatThrownBy(() -> activities.publish(id, edited.version())).isInstanceOf(ConflictException.class);
        assertThat(auditCount(id.toString())).isEqualTo(4);
    }

    @Test
    @DisplayName("管理员可通过深链接重读草稿活动的完整正文和当前版本")
    void readActivityDetail() throws Exception {
        var content = new ActivityContent("春季活动", "摘要", "参加规则", null, START, START.plusSeconds(3600));
        IncentiveConfigRevision created = activities.create(content, 0);

        mvc.perform(get("/api/v1/admin/incentives/activities/{id}", created.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(created.id()))
                .andExpect(jsonPath("$.body").value("参加规则"))
                .andExpect(jsonPath("$.publishStatus").value("DRAFT"))
                .andExpect(jsonPath("$.version").value(created.version()));
    }

    @Test
    @DisplayName("停用任务的详情保留已领取数，忽略仍在进行的进度")
    void readTaskDetail() throws Exception {
        IncentiveConfigRevision created = tasks.create(new TaskSettings("DETAIL", "任务", "详情",
                new TaskRule(2, 1, 0), false, 0));
        UUID id = UUID.fromString(created.id());
        jdbc.sql("""
                INSERT INTO user_task_progress (user_id,task_id,current_value,status,claimed_at)
                VALUES (gen_random_uuid(),?,2,'CLAIMED',now()),(gen_random_uuid(),?,1,'IN_PROGRESS',NULL)
                """).params(id, id).update();

        mvc.perform(get("/api/v1/admin/incentives/tasks/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("DETAIL"))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.claimedCount").value(1))
                .andExpect(jsonPath("$.version").value(created.version()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"activities", "tasks"})
    @DisplayName("目标不存在时活动和任务的深链接返回 404")
    void missingDetail(String resource) throws Exception {
        mvc.perform(get("/api/v1/admin/incentives/{resource}/{id}", resource, UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("活动有效窗口必须有正向时长")
    void rejectsEmptyWindow() {
        assertThatThrownBy(() -> new ActivityContent("标题", "摘要", "正文", null, START, START))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("活动修订提交非 HTTPS 封面时保留原草稿与创建审计")
    void rejectsUnsafeCover() throws Exception {
        IncentiveConfigRevision draft = activities.create(new ActivityContent("导览", "摘要", "正文", null,
                START, START.plusSeconds(3600)), 0);
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        String request = """
                {"title":"导览","summary":"摘要","body":"正文","coverUrl":"http://example.org/cover",
                 "startsAt":"2026-01-01T00:00:00Z","endsAt":"2026-01-02T00:00:00Z","expectedVersion":%d}
                """.formatted(draft.version());

        mvc.perform(put("/api/v1/admin/incentives/activities/{id}", draft.id()).cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType("application/json").content(request))
                .andExpect(status().isBadRequest());

        assertThat(reader.activity(UUID.fromString(draft.id())).version()).isEqualTo(draft.version());
        assertThat(auditCount(draft.id())).isOne();
    }

    @Test
    @DisplayName("停用任务保留已领取人数，改目标和停用分别增加版本")
    void taskClaimsRemainVisible() {
        TaskSettings draft = new TaskSettings("CHECKIN", "签到", "每日累计", new TaskRule(1, 1, 0), true, 1);
        IncentiveConfigRevision created = tasks.create(draft);
        UUID id = UUID.fromString(created.id());
        jdbc.sql("""
                INSERT INTO user_task_progress (user_id,task_id,current_value,status,claimed_at)
                VALUES (gen_random_uuid(),?,1,'CLAIMED',now()),(gen_random_uuid(),?,0,'IN_PROGRESS',NULL)
                """).params(id, id).update();

        IncentiveConfigRevision edited = tasks.revise(id, created.version(),
                new TaskSettings(draft.code(), draft.title(), draft.description(), new TaskRule(3, 2, 1), null, 2));
        IncentiveConfigRevision disabled = tasks.status(id, edited.version(), false);

        assertThat(reader.tasks()).filteredOn(row -> row.id().equals(id)).singleElement()
                .isEqualTo(new AdminTask(id, "CHECKIN", "签到", "每日累计", 3, 2, 1, false, 2, 1, disabled.version()));
        assertThat(auditCount(id.toString())).isEqualTo(3);
    }

    @Test
    @DisplayName("徽章按旧版本或跨级门槛提交均被拒绝，基础门槛固定为零")
    void preservesBadgeLadder() {
        assertThatThrownBy(() -> badges.revise("MEMBER", new BadgeRevision("初识", "基础", 1, "member", true), 0))
                .isInstanceOf(BusinessException.class);
        long nextTier = reader.badges().get(2).requiredReputation();
        assertThatThrownBy(
                () -> badges.revise("CONTRIBUTOR", new BadgeRevision("贡献者", "参与", nextTier, "star", true), 0))
                .isInstanceOf(BusinessException.class);

        IncentiveConfigRevision saved = badges.revise("CONTRIBUTOR", new BadgeRevision("贡献者", "参与", 8, "star", false),
                0);

        assertThatThrownBy(() -> badges.revise("CONTRIBUTOR", new BadgeRevision("贡献者", "参与", 9, "star", false), 0))
                .isInstanceOf(ConflictException.class);
        assertThat(reader.badges().get(1)).satisfies(row -> {
            assertThat(row.requiredReputation()).isEqualTo(8);
            assertThat(row.enabled()).isFalse();
            assertThat(row.version()).isEqualTo(saved.version());
        });
        assertThat(auditCount("CONTRIBUTOR")).isOne();
    }

    @Test
    @DisplayName("任务编码冲突经完整 HTTP 写链路返回 409，保留首次创建的审计")
    void duplicateTaskCode() throws Exception {
        tasks.create(new TaskSettings("DAILY", "签到", "每日累计", new TaskRule(1, 1, 0), true, 0));
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");

        mvc.perform(post("/api/v1/admin/incentives/tasks").cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType("application/json")
                .content("""
                                {"code":"DAILY","title":"重复任务","description":"测试","targetValue":1}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(reader.tasks()).filteredOn(row -> row.code().equals("DAILY")).hasSize(1);
    }

    @Test
    @DisplayName("两个相邻门槛分别修订时，只能提交一笔会与另一笔交叉的变更")
    void concurrentTierEdits() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        // 两条线程分别提交独立事务，沿用测试管理员身份以验证实际审计写入。
        try (ExecutorService pool = new DelegatingSecurityContextExecutorService(
                Executors.newVirtualThreadPerTaskExecutor())) {
            Future<Boolean> third = pool.submit(editAfter(start, "TRUSTED", 90));
            Future<Boolean> fourth = pool.submit(editAfter(start, "VETERAN", 80));
            start.countDown();

            assertThat(third.get(10, TimeUnit.SECONDS)).isNotEqualTo(fourth.get(10, TimeUnit.SECONDS));
        }
        assertThat(reader.badges().get(2).requiredReputation()).isLessThan(reader.badges().get(3).requiredReputation());
    }

    private Callable<Boolean> editAfter(CountDownLatch start, String code, long threshold) {
        return () -> {
            start.await(5, TimeUnit.SECONDS);
            try {
                badges.revise(code, new BadgeRevision("徽章", "门槛测试", threshold, "icon", true), 0);
                return true;
            } catch (BusinessException crossesAdjacentTier) {
                return false;
            }
        };
    }

    private int auditCount(String target) {
        return jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?")
                .param(target).query(Integer.class).single();
    }
}
